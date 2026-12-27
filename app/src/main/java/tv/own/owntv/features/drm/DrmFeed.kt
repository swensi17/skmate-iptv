package tv.own.owntv.features.drm

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.LiveViewModel

private const val SECOND_MS = 1_000L

/** web/packages/drm/src/prefs.ts, FIRST_LOOK. */
private const val FIRST_LOOK = """{"lines":25,"picture":"window","side":"right","palette":0}"""

/**
 * The DRM design's contract over the app's own live screen: the same channels, favourites, history, archive and
 * player, read from [vm] and never kept a second time. Only changes go to the page.
 */
internal class DrmFeed(
    private val vm: LiveViewModel,
    private val settings: SettingsRepository,
    shell: StateFlow<DrmShell>,
    private val words: DrmWords,
    private val scope: CoroutineScope,
    private val act: DrmHands,
) {
    private var say: (String) -> Unit = {}
    private val lists = DrmLists(vm, shell, words, act.watch::listed)
    private val picture = DrmPicture(vm, shell, words, act.watch::plays)
    private val guide = DrmGuide(vm, lists::get)
    private val arrange = DrmArrange(vm, lists, scope)

    private var started = false

    /** A page is up. [bare]: it stands in the place of one the viewer has already had on the screen. */
    fun meet(bare: Boolean, to: (String) -> Unit) = if (started) again(bare, to) else start(to)

    /** The page is up: it is told everything, then what changes. */
    private fun start(to: (String) -> Unit) {
        started = true
        say = to
        scope.launch {
            hello(false)
            // The page may be another one by the time something changes.
            launch { lists.run { say(it) } }
            launch { picture.run(this) { say(it) } }
            launch { guide.run { say(it) } }
        }
    }

    /** A new page in the place of one taken off the memory: first the picture, so that it opens no list over it. */
    private fun again(bare: Boolean, to: (String) -> Unit) {
        say = to
        scope.launch {
            picture.again(say)
            hello(bare)
            lists.whole()
        }
    }

    /** There is no page for a while; the picture is still watched. */
    fun rest() {
        say = {}
        guide.rest()
    }

    private suspend fun hello(again: Boolean) {
        val last = vm.lastWatchedLiveChannel()?.takeIf { vm.isVisibleToActiveProfile(it) }
        val prefs = settings.drmPrefs.first() ?: FIRST_LOOK.takeIf { act.known }
        say(DrmSay.hello(words.language, prefs, last?.id, vm.selectedKey.value.drmCode(), again))
    }

    fun heard(ask: DrmAsk) {
        when (ask) {
            is DrmAsk.Open -> open(ask)
            is DrmAsk.OpenAt -> openAt(ask)
            is DrmAsk.Favorite -> lists[ask.channel]?.let(vm::toggleFavorite)
            is DrmAsk.Prefs -> scope.launch { settings.setDrmPrefs(ask.text) }
            else -> if (!picture.heard(ask, say) && !guide.heard(ask, scope, say) && !arrange.heard(ask)) outside(ask)
        }
    }

    /** What is not the live screen's but the app's around it. */
    private fun outside(ask: DrmAsk) {
        when (ask) {
            DrmAsk.Ready -> act.ready()
            is DrmAsk.Failed -> act.failed(ask.message)
            DrmAsk.Leave -> act.leave()
            is DrmAsk.Picture -> {
                act.watch.over(ask.open)
                act.actions().picture(ask.box)
            }
            is DrmAsk.Playlist -> act.actions().playlist(ask.id)
            DrmAsk.Reload -> act.actions().reload()
            is DrmAsk.Settings -> act.actions().settings(ask.playlists)
            DrmAsk.Search -> act.actions().search()
            DrmAsk.Exit -> act.actions().exit()
            else -> Unit
        }
    }

    private fun open(ask: DrmAsk.Open) {
        val ch = lists[ask.channel] ?: return
        val rail = lists.rail(ask.category)
        picture.opens(ask.category)
        // The channels screen stands on the same category when the design is changed back.
        rail?.let { vm.select(it.key) }
        vm.watchFullscreen(ch, rail?.list.orEmpty())
        show(ch)
    }

    private fun openAt(ask: DrmAsk.OpenAt) {
        val ch = lists[ask.channel] ?: return
        picture.opens()
        scope.launch {
            val programme = if (ask.exact) null else guide.programmeAt(ch, ask.at)
            val back = ((System.currentTimeMillis() - ask.at) / SECOND_MS).toInt()
            if (programme != null) vm.playCatchupProgramme(ch, programme)
            if (programme != null || (back > 0 && vm.playCatchupAt(ch, back))) show(ch)
        }
    }

    /** With Live TV set to another player the channel went there: no full screen of ours opens over nothing. */
    private fun show(ch: ChannelEntity) {
        if (vm.opensHere(ch)) act.actions().watch()
    }
}
