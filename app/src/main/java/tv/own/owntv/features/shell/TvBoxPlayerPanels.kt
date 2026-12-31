package tv.own.owntv.features.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.ListLookMenu
import tv.own.owntv.features.live.LookStep
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.features.live.headerLabel
import tv.own.owntv.features.live.rememberListLook
import tv.own.owntv.features.shell.components.CategoryContextMenu
import tv.own.owntv.features.shell.components.LocalChannelRowAction
import tv.own.owntv.features.shell.components.LocalOnAirAsk
import tv.own.owntv.features.shell.components.LocalPanelLook
import tv.own.owntv.features.shell.components.LocalRowPlaylists
import tv.own.owntv.features.shell.components.PanelLook
import tv.own.owntv.features.shell.components.TvBoxPanels
import tv.own.owntv.features.shell.components.TvBoxCategoryColumn
import tv.own.owntv.features.shell.components.TvBoxChannelPanel

private const val HISTORY_FROM_X = 48f

/** The lists over a playing archive know what is watched, and [onLive] is their way out of it to the live picture. */
@Suppress("FunctionNaming")
@Composable
private fun WatchedArchiveScope(
    watched: tv.own.owntv.features.live.WatchedArchive?,
    onLive: (ChannelEntity) -> Unit,
    content: @Composable () -> Unit,
) {
    androidx.compose.runtime.CompositionLocalProvider(
        tv.own.owntv.features.live.LocalWatchedArchive provides watched,
        tv.own.owntv.features.live.LocalWatchLive provides onLive,
        content = content,
    )
}

/** The recently watched panel sliding in over the player, archive or live; a held OK opens the channel's menu. */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun TvBoxHistoryPanel(
    liveVm: LiveViewModel,
    channels: List<ChannelEntity>,
    currentId: Long?,
    nowProgrammes: Map<Long, XtEpgEntry>,
    watchedAt: Map<Long, Long>,
    onClose: () -> Unit,
) {
    val playingGuide by liveVm.zapGuide.collectAsStateWithLifecycle()
    val watched by liveVm.watchedArchive.collectAsStateWithLifecycle()
    val title = stringResource(R.string.content_category_recently_watched)
    var channelMenu by remember { mutableStateOf<ChannelEntity?>(null) }
    // What was read as the panel opened, then the list as the menu changes it.
    val fresh by remember(liveVm) { liveVm.historyRows() }.collectAsStateWithLifecycle(null)
    val rows = remember(fresh, channels) { fresh?.map { it.channel } ?: channels }
    val times = remember(fresh, watchedAt) { fresh?.associate { it.channel.id to it.watchedAt } ?: watchedAt }
    if (rows.isEmpty()) {
        androidx.compose.runtime.LaunchedEffect(Unit) { onClose() }
        return
    }
    WatchedArchiveScope(watched, onLive = { liveVm.playPicked(it); onClose() }) {
        PanelEnter(fromX = HISTORY_FROM_X) {
            CompositionLocalProvider(LocalRowPlaylists provides rowPlaylists(liveVm, rows)) {
            TvBoxChannelPanel(
                channels = rows,
                currentId = currentId,
                title = title,
                nowProgrammes = nowProgrammes,
                scheduleFor = liveVm::scheduleFor,
                playingGuide = playingGuide,
                watchedAt = times,
                onSelect = { liveVm.returnTo(it); onClose() },
                onDismiss = onClose,
                onChannelMenu = { channelMenu = it },
                active = channelMenu == null,
                modifier = Modifier.fillMaxSize(),
            )
            }
        }
    }
    channelMenu?.let { ch ->
        tv.own.owntv.features.live.PlayerChannelMenu(
            vm = liveVm,
            channel = ch,
            categoryKey = LiveKey.History,
            categoryTitle = title,
            onPlaying = { channelMenu = null; onClose() },
            onDone = { channelMenu = null },
        )
    }
}

/**
 * The TV-box player's ◀ panels, kept out of [OwnTVShell] (whose body is already at the size the
 * Android verifier accepts): the channel panel, with the categories column beside it when open, and
 * a category's options on a long OK. Back after previewing other channels returns to the one that was on.
 * With the live preview switched off a channel changes only on OK, never by resting on a row.
 */
@Composable
internal fun TvBoxPlayerPanels(
    liveVm: LiveViewModel,
    previewChannel: ChannelEntity?,
    zapChannels: List<ChannelEntity>,
    title: String,
    categoryKey: LiveKey?,
    nowProgrammes: Map<Long, XtEpgEntry>,
    railItems: List<LiveRailItem>,
    railCounts: Map<LiveKey, Int>,
    categoriesOpen: Boolean,
    categoriesWidth: Dp,
    dockProgress: () -> Float,
    onClose: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    // The channel that was on when the panel opened, while the panel previews others.
    var startChannel by remember { mutableStateOf<ChannelEntity?>(null) }
    var categoryMenu by remember { mutableStateOf<LiveRailItem?>(null) }
    var channelMenu by remember { mutableStateOf<ChannelEntity?>(null) }
    val look = remember { PanelLook() }
    if (zapChannels.isNotEmpty()) {
        val playingGuide by liveVm.zapGuide.collectAsStateWithLifecycle()
        val watched by liveVm.watchedArchive.collectAsStateWithLifecycle()
        val loading by liveVm.previewEngine.buffering.collectAsStateWithLifecycle()
        val previewOn by liveVm.livePreviewEnabled.collectAsStateWithLifecycle()
        val dwellOn by org.koin.compose.koinInject<tv.own.owntv.core.settings.SettingsRepository>()
            .playerPanelDwell.collectAsStateWithLifecycle(false)
        WatchedArchiveScope(watched, onLive = { liveVm.ensurePlaying(it); startChannel = null; onClose() }) {
        CompositionLocalProvider(
            LocalChannelRowAction provides remember(liveVm) { starKey(liveVm) },
            LocalRowPlaylists provides rowPlaylists(liveVm, zapChannels),
            LocalPanelLook provides look,
            LocalOnAirAsk provides remember(liveVm) { { rows -> liveVm.ensureNowPlaying(rows) } },
        ) {
        TvBoxChannelPanel(
            channels = remember(zapChannels, categoryKey) {
                tv.own.owntv.ui.theme.NumberingPrefs.placed(zapChannels, categoryKey)
            },
            currentId = previewChannel?.id,
            // Named as on the channels screen.
            title = railItems.firstOrNull { it.key == categoryKey }?.headerLabel() ?: title,
            nowProgrammes = nowProgrammes,
            scheduleFor = liveVm::scheduleFor,
            playingGuide = playingGuide,
            // The channel whose archive plays: the panel closes and the archive goes on.
            onSelect = { liveVm.returnTo(it); startChannel = null; onClose() },
            onDismiss = {
                startChannel?.let { start -> if (start.id != previewChannel?.id) liveVm.ensurePlaying(start) }
                startChannel = null
                liveVm.listOfPlaying()
                onClose()
            },
            onOpenCategories = { liveVm.showCategories() },
            onPreview = { ch: ChannelEntity ->
                if (startChannel == null) startChannel = previewChannel
                liveVm.ensurePlaying(ch)
            }.takeIf { previewOn && dwellOn && watched == null }, // resting on a row does not end the archive
            onChannelMenu = { channelMenu = it },
            // The channel's archive under the picture: OK on an aired programme plays it.
            archiveFor = liveVm::catchupProgrammes,
            onPlayArchive = { ch, programme ->
                startChannel = null
                val playing = watched?.takeIf { it.channelId == ch.id }?.atMs
                // The one being watched goes on where it is.
                if (playing == null || playing !in programme.startMs until programme.stopMs) {
                    liveVm.playCatchupProgramme(ch, programme)
                }
                onClose()
            },
            active = !categoriesOpen && channelMenu == null,
            loading = loading,
            dockProgress = dockProgress,
            modifier = Modifier.fillMaxSize().slideInFromLeft(Unit),
        )
        }
        }
    }
    channelMenu?.let { ch ->
        tv.own.owntv.features.live.PlayerChannelMenu(
            vm = liveVm,
            channel = ch,
            categoryKey = categoryKey,
            categoryTitle = title,
            onPlaying = { channelMenu = null; startChannel = null; onClose() },
            onDone = { channelMenu = null },
        )
    }
    if (look.isOpen) {
        val here = rememberListLook(liveVm, hasWindow = !TvBoxPanels.threeColumns)
        ListLookMenu(here, LookStep.MAIN) {
            look.isOpen = false
            runCatching { look.button.requestFocus() }
        }
    }
    if (categoriesOpen) {
        TapBeside { liveVm.hideCategoryBrowser() }
        TvBoxCategoryColumn(
            modifier = Modifier.slideInFromLeft(categoriesOpen, over = categoriesWidth),
            railItems = railItems,
            railCounts = railCounts,
            currentKey = categoryKey,
            onSelect = { key -> liveVm.loadChannelsForCategory(key) },
            onFollow = { key -> liveVm.loadChannelsForCategory(key, keepOpen = true) },
            onDismiss = { liveVm.hideCategoryBrowser() },
            onBack = {
                liveVm.hideCategoryBrowser()
                startChannel = null
                liveVm.listOfPlaying()
                onClose()
            },
            width = categoriesWidth,
            onLongSelect = { categoryMenu = it },
            paused = categoryMenu != null,
            // The categories stay beside the menu, as on the home screen.
            onOpenMenu = { startChannel = null; onOpenMenu() },
        )
        categoryMenu?.let { item ->
            CategoryContextMenu(
                categoryName = item.displayLabel(),
                canHide = item.key is LiveKey.Folder || item.key is LiveKey.Custom,
                canMove = false,
                onHide = { liveVm.hideCategory(item.key); categoryMenu = null },
                onMove = {},
                resetLabel = stringResource(if (item.key is LiveKey.Custom) R.string.content_category_restore_custom else R.string.content_category_restore_playlist),
                onReset = { liveVm.restoreCategory(item.key); categoryMenu = null },
                onDismiss = { categoryMenu = null },
            )
        }
    }
}

/** The names of the playlists [channels] are from; empty while they are all from one. */
@Composable
private fun rowPlaylists(vm: LiveViewModel, channels: List<ChannelEntity>): Map<Long, String> {
    val marks by vm.playlistMarks.collectAsStateWithLifecycle()
    return remember(marks, channels) {
        if (channels.all { it.sourceId == channels[0].sourceId }) emptyMap() else marks.mapValues { it.value.name }
    }
}

/** The remote's favourite button in the channel list over the picture: the channel under the cursor. */
private fun starKey(vm: LiveViewModel) = { action: RemoteShortcutAction, channel: ChannelEntity ->
    val star = action == RemoteShortcutAction.TOGGLE_FAVORITE
    if (star) vm.toggleFavorite(channel)
    star
}

/**
 * The one entrance of every panel that opens over the picture (the guide, the channels, the recently watched):
 * it fades in while sliding a few dozen pixels from the edge it belongs to, over the same time and curve, so
 * they all arrive the same way instead of cutting in. The first frame (where the panel is built, the costly
 * one) passes before the motion starts, so the motion itself is not what drops frames. Off with Animations off.
 * [startAlpha] above zero is for a panel that replaces a screen instead of lying over one: the old screen is gone at once,
 * so starting from nothing would leave an empty page for a few frames.
 */
@Composable
internal fun PanelEnter(fromX: Float = 0f, fromY: Float = 0f, startAlpha: Float = 0f, content: @Composable () -> Unit) {
    val duration = tv.own.owntv.ui.theme.MotionPrefs.layerMs(PANEL_ENTER_MS)
    // Drawn see-through a panel of the whole screen is a second screen to a weak box: there it only slides.
    val fades = tv.own.owntv.ui.theme.MotionPrefs.active
    val progress = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(if (duration == 0) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (duration == 0) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        progress.animateTo(1f, androidx.compose.animation.core.tween(duration, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val side = androidx.compose.ui.platform.LocalLayoutDirection.current.sign()
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            val left = 1f - progress.value
            // Each thing fades by itself: one see-through layer of the whole screen costs a second screen.
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            alpha = if (fades) startAlpha + (1f - startAlpha) * progress.value else 1f
            translationX = left * fromX * side * density
            translationY = left * fromY * density
        },
    ) { content() }
}

internal const val PANEL_ENTER_MS = 170

/** The guide over the full-screen picture, which keeps playing behind it. Back closes it. */
@Composable
internal fun TvBoxGuideOverlay(liveVm: LiveViewModel, focusChannelId: Long?, onClose: () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(
        tv.own.owntv.ui.theme.LocalStagePalette provides tv.own.owntv.ui.theme.StagePalette.Dark,
        tv.own.owntv.ui.theme.LocalStageAccentOverride provides tv.own.owntv.ui.theme.sheetAccent,
    ) {
        // The guide's own handlers, composed after, go first.
        BackHandler { onClose() }
        // The list the watched channel came from, else its own category: taken once, as the guide opens.
        val openOn = remember {
            val channel = liveVm.previewChannel.value
            liveVm.zapListKey.value?.takeIf { liveVm.zapChannels.value.any { it.id == channel?.id } }
                ?: channel?.categoryId?.let { LiveKey.Folder(it) }
                ?: LiveKey.All
        }
        Box(Modifier.fillMaxSize().background(GuideScrim)) {
            tv.own.owntv.features.epg.EpgScreen(
                onPlayChannel = { ch, _ -> liveVm.watchFromGuide(ch); onClose() },
                onPlayCatchup = { ch, prog -> liveVm.playCatchupProgramme(ch, prog); onClose() },
                previewEnabled = false,
                liveMode = true,
                overlay = true,
                focusChannelId = focusChannelId,
                overlayKey = openOn,
                onListView = onClose,
                restoreFocus = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Behind the guide drawn over the playing picture: dark enough to read, light enough to see through. */
private val GuideScrim = Color(0xC7000000)

/**
 * The full-screen picture's layout while the channel panel is open: laid out at the in-between size from
 * the whole screen to the panel's corner ([progress] 0 → 1). The categories and the menu open over the panel, and
 * the picture stays as it is. A SurfaceView ignores layer scaling, so the size itself is animated.
 */
@Composable
internal fun rememberVideoDock(
    docked: Boolean,
    progress: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
): Modifier {
    val spec = androidx.compose.animation.core.tween<Float>(DockAnimMs, easing = androidx.compose.animation.core.FastOutSlowInEasing)
    androidx.compose.runtime.LaunchedEffect(docked) { progress.animateTo(if (docked) 1f else 0f, spec) }
    // The panel's guide open over the list: the picture steps right and narrows with it, in the guide's own time.
    val guideShift by androidx.compose.animation.core.animateDpAsState(
        if (docked) {
            tv.own.owntv.features.shell.components.TvBoxPanels.pictureShift
        } else {
            Dp(0f)
        },
        androidx.compose.animation.core.tween(tv.own.owntv.ui.theme.MotionPrefs.slideMs(tv.own.owntv.features.live.GUIDE_SLIDE_MS)),
        label = "dockGuideShift",
    )
    return Modifier.fillMaxSize().layout { measurable, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val t = progress.value
        if (t <= 0f) {
            val p = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
            layout(w, h) { p.place(0, 0) }
        } else {
            fun lerp(a: Float, b: Float) = a + (b - a) * t
            val dock = tv.own.owntv.features.shell.components.TvBoxDock
            val dockW = dock.width(w.toDp(), guideShift)
            val dw = lerp(w.toFloat(), dockW.toPx()).roundToInt().coerceAtLeast(1)
            val dh = lerp(h.toFloat(), (dockW * 9f / 16f).toPx()).roundToInt().coerceAtLeast(1)
            val p = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(dw, dh))
            val x = lerp(0f, (dock.Left + guideShift).toPx()).roundToInt()
            // The corner is at the end of the line, beside the list: in Arabic on the left.
            layout(w, h) { p.placeRelative(x, lerp(0f, dock.Top.toPx()).roundToInt()) }
        }
    }
}

/** The picture moving into the panel's corner, and back. */
private val DockAnimMs: Int get() = if (tv.own.owntv.ui.theme.MotionPrefs.smooth) tv.own.owntv.ui.theme.MotionPrefs.ms(220) else 0

/**
 * A panel over the picture slides in from the left when it appears (and again when [key] changes), at the one
 * motion setting the side menu and a channel opening use; at once when that setting is off. A solid panel comes in
 * whole, from [over] past the edge; without it the way is a quarter of the screen, and the panel fades in.
 */
@Composable
private fun Modifier.slideInFromLeft(key: Any, over: Dp? = null): Modifier {
    // The categories, wide and full of rows, are there at once with the light look, as on the channels screen.
    val motion = tv.own.owntv.ui.theme.MotionPrefs
    val time = if (over != null) motion.dur(PANEL_SLIDE_MS) else motion.layerMs(PANEL_SLIDE_MS)
    val isFading = tv.own.owntv.ui.theme.MotionPrefs.active
    val shift = androidx.compose.runtime.remember(key) { androidx.compose.animation.core.Animatable(if (time > 0) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(shift) {
        shift.animateTo(
            0f,
            androidx.compose.animation.core.tween(
                time,
                easing = androidx.compose.animation.core.FastOutSlowInEasing,
            ),
        )
    }
    if (over != null) return slidOverEnd { -shift.value * over.toPx() / size.width }
    return slidOverEnd { -shift.value * 0.25f }.graphicsLayer {
        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
        alpha = if (isFading) 1f - shift.value else 1f
    }
}

internal const val PANEL_SLIDE_MS = 160
