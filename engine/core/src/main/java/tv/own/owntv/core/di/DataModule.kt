package tv.own.owntv.core.di

import kotlinx.coroutines.flow.map
import okhttp3.OkHttpClient
import okhttp3.Protocol
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import tv.own.owntv.core.backup.BackupManager
import tv.own.owntv.core.database.BulkInsertHelper
import tv.own.owntv.core.backup.UserDataResolver
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.download.EarlierDownloads
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.network.withFreshConnections
import tv.own.owntv.core.parser.M3uParser
import tv.own.owntv.core.parser.XtreamClient
import tv.own.owntv.core.launcher.LauncherIntegrationRepository
import tv.own.owntv.core.launcher.LauncherLaunchResolver
import tv.own.owntv.core.launcher.LauncherRecommendationPlanner
import tv.own.owntv.core.repository.EpgRepository
import tv.own.owntv.core.repository.SeriesRepository
import tv.own.owntv.core.repository.SourceRepository
import tv.own.owntv.core.tv.TvHomeRepository
import tv.own.owntv.core.tv.LiveLogoPosterArt
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.core.sync.SyncManager
import tv.own.owntv.core.sync.work.CatalogSyncScheduler
import tv.own.owntv.core.sync.work.EpgSyncScheduler
import tv.own.owntv.core.weather.WeatherRepository
import java.util.concurrent.TimeUnit

/** Networking, parsers, sync engine, and repositories. */
val dataModule = module {
    // Live snapshot of the global proxy. Backs OkHttp's ProxySelector/Authenticator AND mpv's http-proxy,
    // so the proxy can be toggled at runtime without rebuilding the singleton OkHttpClient below.
    single { tv.own.owntv.core.network.ProxyConfigHolder(get<tv.own.owntv.core.settings.SettingsRepository>().proxyConfig) }
    // Live snapshot of the global custom DNS (plain UDP or DoH). Same pattern as proxy — reads the
    // live DataStore snapshot so DNS can be toggled without rebuilding the OkHttpClient singleton.
    single { tv.own.owntv.core.network.DnsConfigHolder(get<tv.own.owntv.core.settings.SettingsRepository>().dnsConfig) }
    // Servers of the playlists whose bad certificate the viewer accepted; empty until they do. Same live pattern.
    single {
        tv.own.owntv.core.network.TrustedServers(
            tv.own.owntv.core.repository.trustedPlaylistServers(
                get<tv.own.owntv.core.settings.SettingsRepository>().trustedSourceIds, get(),
            ),
        )
    }
    single {
        val trustedServers = get<tv.own.owntv.core.network.TrustedServers>()
        val proxyHolder = get<tv.own.owntv.core.network.ProxyConfigHolder>()
        val dnsHolder = get<tv.own.owntv.core.network.DnsConfigHolder>()
        val trust = tv.own.owntv.core.network.ExtraTrustAnchors(
            androidContext().resources.openRawResource(tv.own.owntv.core.R.raw.isrg_extra_roots),
        )
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)  // fast fail on dead host
            .readTimeout(20, TimeUnit.SECONDS)    // detect mid-sync disconnect quickly
            .writeTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)       // let SyncManager handle retries, not OkHttp
            // Global proxy (Approach 1): a ProxySelector/Authenticator that read the live snapshot, so
            // enabling/disabling the proxy takes effect immediately. Proxy off = DIRECT = exact prior
            // behavior. Credentials are never logged.
            .proxySelector(proxyHolder.proxySelector)
            .proxyAuthenticator(proxyHolder.proxyAuthenticator)
            // Global custom DNS: a Dns that reads the live snapshot so the DNS server can be changed
            // at runtime without rebuilding this singleton client. Off = system DNS = exact prior behavior.
            .dns(dnsHolder.dns)
            // Platform trust plus the Let's Encrypt roots older/current devices lack. Clients
            // derived with newBuilder() (streaming, players) inherit it.
            .sslSocketFactory(trustedServers.socketFactory(trust.sslSocketFactory, trust.trustManager), trust.trustManager)
            .hostnameVerifier(trustedServers.hostnameVerifier(okhttp3.internal.tls.OkHostnameVerifier))
            // Force HTTP/1.1. Several IPTV panels / EPG hosts (and their CDNs) have flaky HTTP/2 stacks
            // that send RST_STREAM(PROTOCOL_ERROR) on large/slow responses — e.g. big EPG XML downloads
            // which OkHttp surfaces as "stream was reset: PROTOCOL_ERROR". HTTP/1.1 sidesteps it
            // with no real downside for our mostly-single-stream downloads.
            .protocols(listOf(Protocol.HTTP_1_1))
            // Default a player-style UA for any request that didn't set one (e.g. Coil image loads),
            // since some IPTV panels reject the stock OkHttp UA. Per-source UAs still override this.
            .addInterceptor { chain ->
                val req = chain.request()
                val out = if (req.header("User-Agent").isNullOrBlank()) {
                    req.newBuilder().header("User-Agent", HttpClient.DEFAULT_USER_AGENT).build()
                } else {
                    req
                }
                chain.proceed(out)
            }
            .build()
    }
    // The playback engines' client: same proxy/DNS/UA/protocol configuration as the singleton above,
    // but its own connection pool, so a live stop can evict *stream* sockets without dropping keep-alive
    // for EPG, panel API, metadata and image traffic.
    single { tv.own.owntv.core.network.StreamingHttpClient(get(), get()) }
    // Live timeshift buffers download on the streaming client, as the players would.
    single {
        tv.own.owntv.core.timeshift.TimeshiftManager(
            androidContext(),
            get<tv.own.owntv.core.network.StreamingHttpClient>().client,
        )
    }
    single { HttpClient(get()) }
    single { ConnectivityObserver(androidContext()) }
    single { CustomizationStore(androidContext()) }
    single { tv.own.owntv.core.epg.LogoFiles(androidContext(), get()) }
    single {
        tv.own.owntv.core.epg.SpareGuide(androidContext(), get(), get()) {
            tv.own.owntv.core.epg.GuideDefaults.read(androidContext().assets)
        }
    }
    // settings, sourceDao, customize, channelDao, epgDao, epgRepository, profileDao, epgSources, spare, categoryDao
    single {
        val missed = tv.own.owntv.core.epg.MissedNames(java.io.File(androidContext().filesDir, "names-without-guide"))
        tv.own.owntv.core.epg.GuideAutoLink(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), missed)
    }
    single { tv.own.owntv.core.epg.EpgSourceStore(androidContext()) }
    // The screen layout an AI assistant set through MCP (empty = the standard look).
    single { tv.own.owntv.core.uispec.UiSpecStore(androidContext()) }
    single { tv.own.owntv.core.player.ForceMpvStore(androidContext(), get()) }
    // Per-channel "watched without a picture" memory, for the mobile audio-only mode.
    single { tv.own.owntv.core.player.AudioOnlyStore(androidContext(), get()) }
    // Per-item zoom/volume the player remembers (playbackPrefsDao, settings).
    single { tv.own.owntv.core.player.PlaybackPrefsStore(dao = get(), settings = get(), quirks = get()) }
    single { tv.own.owntv.core.player.ExternalPlayerLauncher(androidContext()) }
    // store, sourceDao, epgRepository
    single { tv.own.owntv.core.epg.EpgMigration(get(), get(), get()) }
    single { M3uParser() }
    single { XtreamClient(get()) }
    // Stalker portal: protocol client on the shared OkHttpClient + in-memory sessions.
    single { tv.own.owntv.core.stalker.StalkerClient(get()) }
    single { tv.own.owntv.core.stalker.StalkerAuthManager(get()) }
    single { tv.own.owntv.core.stalker.StreamUrlResolver(get(), get()) }
    // The portal's own guide — the only EPG a Stalker portal that publishes no XMLTV has.
    single { tv.own.owntv.core.stalker.StalkerEpgLoader(get(), get()) }
    // http, xtreamClient, stalkerAuth — the Test button behind each saved playlist row.
    single { tv.own.owntv.core.repository.SourceTester(get(), get(), get()) }
    // Measuring how many streams a provider really allows, for the ones that never say.
    single { tv.own.owntv.core.live.ConnectionProbe(get()) }
    single { tv.own.owntv.core.live.ProbeChannelSource(get(), get(), get(), get(), get()) }
    single { tv.own.owntv.core.live.ConnectionLimits(get(), get(), get(), get()) }
    // TMDB metadata enrichment: one provider, three tiers resolved from SettingsRepository.
    // Opaque per-install id sent to the default Worker only, so one abusive install can be capped
    // without blocking the IP address a whole household/carrier NAT shares.
    single { tv.own.owntv.core.metadata.OwnTVClientId(androidContext()) }
    // Per-install allowance for the shared default Worker (40/min, 150/hr, 400/day). Own key and
    // self-hosted server are never metered.
    single { tv.own.owntv.core.metadata.MetadataBudget(androidContext()) }
    single { tv.own.owntv.core.metadata.TmdbWays(androidContext()) }
    single<tv.own.owntv.core.metadata.MetadataProvider> {
        val locales = get<tv.own.owntv.core.i18n.LocaleStore>()
        val quick = tv.own.owntv.core.network.HttpClient(
            get<OkHttpClient>().newBuilder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(7, TimeUnit.SECONDS).build(),
        )
        val ahead = tv.own.owntv.core.metadata.MetadataBudget(
            androidContext(), limitMinute = 30, limitHour = 120, limitDay = 300, prefix = "ahead_",
        )
        tv.own.owntv.core.metadata.TmdbProvider(get(), get(), get(), get(), get(), quick, ahead) {
            locales.currentTag.value.ifBlank { java.util.Locale.getDefault().language }
        }
    }
    // provider, metadataDao, settings, overrideStore — the on-demand resolve + cache orchestrator.
    single { tv.own.owntv.core.metadata.MetadataRepository(get(), get(), get(), get(), get()) }
    single { tv.own.owntv.core.metadata.OriginalLanguageLookup(get(), get(), get()) }
    // The poster and description of a film or series on air (the player's info, the channel panel).
    single {
        val locales = get<tv.own.owntv.core.i18n.LocaleStore>()
        tv.own.owntv.core.metadata.ProgrammeArtLookup(get(), get()) { locales.currentTag.value }
    }
    // Films and series of a playlist made of cinema channels: TMDB's word on their titles, kept for a month.
    single { tv.own.owntv.core.metadata.CinemaLookup(androidContext(), get(), get()) }
    // Rows of the playlist's own films and series; TMDB's best known ones are kept in a file for three days.
    single { tv.own.owntv.core.picks.FilmCatalogStore(androidContext(), get()) }
    single {
        val locales = get<tv.own.owntv.core.i18n.LocaleStore>()
        tv.own.owntv.core.picks.MoviePicks(get(), get(), get(), get()) {
            locales.currentTag.value.ifBlank { java.util.Locale.getDefault().language }
        }
    }
    single {
        val locales = get<tv.own.owntv.core.i18n.LocaleStore>()
        tv.own.owntv.core.picks.SeriesPicks(get(), get(), get(), get()) {
            locales.currentTag.value.ifBlank { java.util.Locale.getDefault().language }
        }
    }
    // Under a film's page: the other parts, films like it, those of an actor, all from the viewer's own library.
    single { tv.own.owntv.core.picks.FilmMore(get(), get(), get(), get(), get()) }
    // The film hall: SkMate's own catalogue and the list the films of a viewer's library are known by.
    single { tv.own.owntv.core.kino.KinoStore(androidContext(), get()) }
    single { tv.own.owntv.core.kino.KinoLibrary(get(), get(), get(), get(), get()) }
    // Gates the TMDB Trending download to once every 5–8 days per playlist and holds the shared
    // candidate list; deliberately DataStore, not Room (derived state, no migration, no backup).
    single { tv.own.owntv.core.trending.TrendingScheduleStore(androidContext()) }
    single { tv.own.owntv.core.trending.TrendingRepository(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    // Per-content TMDB name overrides: DataStore side-store, no Room schema change.
    single { tv.own.owntv.core.metadata.MetadataOverrideStore(androidContext()) }
    // OpenSubtitles: Worker-proxied REST client + Keystore-sealed
    // per-profile sessions + the sign-in/out orchestrator with one-shot silent re-login.
    single { tv.own.owntv.core.subtitles.OpenSubtitlesClient(get(), get(), get()) }
    single { tv.own.owntv.core.subtitles.OpenSubtitlesAuthStore(androidContext()) }
    single { tv.own.owntv.core.subtitles.OpenSubtitlesAccountManager(get(), get()) }
    // context, client, accountManager, okHttpClient, subtitleDao — search/download/cache orchestration
    single { tv.own.owntv.core.subtitles.SubtitleRepository(androidContext(), get(), get(), get(), get()) }
    single { WeatherRepository(get(), get()) }
    // Sports Hub: ESPN straight from the device on the shared client (no Worker, no key). Lazy like
    // everything here — none of it exists, let alone fetches, until a sports screen asks (startup zero-work).
    single<tv.own.owntv.core.sports.SportsSource> { tv.own.owntv.core.sports.EspnSportsSource(get()) }
    single { tv.own.owntv.core.sports.SportsRefreshPolicy() }
    single { tv.own.owntv.core.sports.SportsGate(get()) }
    single {
        val settings = get<tv.own.owntv.core.settings.SettingsRepository>()
        tv.own.owntv.core.sports.SportsRepository(
            source = get(),
            policy = get(),
            gate = get(),
            // The active profile's follow list (every catalogue league with "All sports").
            followed = settings.activeSportsConfig.map { it.followedLeagues() },
            liveRefreshSeconds = settings.activeSportsConfig.map { it.liveRefreshSeconds },
            autoRebuild = settings.activeSportsConfig.map { it.autoRebuild },
            dataDir = androidContext().filesDir,
            activity = get(),
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default),
        ).also { repository ->
            // Goal alerts re-arm from every board built — and so start only with the repository, never at launch.
            get<tv.own.owntv.core.sports.MatchAlertScheduler>()
                .follow(repository.board, settings.activeSportsConfig)
        }
    }
    single {
        val settings = get<tv.own.owntv.core.settings.SettingsRepository>()
        tv.own.owntv.core.sports.SportsCalendar(
            source = get(),
            gate = get(),
            board = get<tv.own.owntv.core.sports.SportsRepository>().board,
            followed = settings.activeSportsConfig.map { it.followedLeagues() },
            refreshDays = settings.activeSportsConfig.map { it.calendarRefreshDays },
            dataDir = androidContext().filesDir,
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default),
        )
    }
    single { tv.own.owntv.core.sports.SportsTeams(get(), get(), get()) }
    // "Where is it live": the database reads (Search's own channel ↔ guide mapping) and the cached ranking.
    single<tv.own.owntv.core.sports.WatchData> {
        tv.own.owntv.core.sports.RoomWatchData(get(), get(), get(), get(), get(), get(), get())
    }
    single { tv.own.owntv.core.sports.WatchReader(get()) }
    single { tv.own.owntv.core.sports.SportOnChannels(get()) }
    single { tv.own.owntv.core.sports.SportsActivityTracker() }
    // Goal alerts (phone): state file in filesDir so a cache clear cannot drop a match being watched.
    single { tv.own.owntv.core.sports.MatchNotifications(androidContext(), get()) }
    single {
        tv.own.owntv.core.sports.MatchAlertScheduler(androidContext(), get(), java.io.File(androidContext().filesDir, "sports"))
    }
    single { tv.own.owntv.core.sports.SportsAlertsSetup(androidContext(), get(), get(), get(), get(), get()) }
    // Per-item VOD engine pins made with the player's gear toggle (VOD counterpart of ForceMpvStore).
    single { tv.own.owntv.core.player.VodEngineStore(androidContext(), get()) }
    // Remote (companion) add-source LAN server — one shared instance for Setup + Settings.
    single { tv.own.owntv.core.companion.CompanionController(androidContext(), get(), get()) }
    // Local sync between two OwnTV devices on the same Wi-Fi. The payload is a
    // backup container, the listener is the companion server, and the merge is the restore path —
    // what is new here is the client, the pairing and the discovery.
    single { tv.own.owntv.core.sync.local.PairedDeviceStore(androidContext()) }
    single { tv.own.owntv.core.sync.local.LocalSyncClient() }
    single { tv.own.owntv.core.sync.local.LocalSyncDiscovery(androidContext()) }
    single {
        tv.own.owntv.core.sync.local.LocalSyncManager(
            context = androidContext(),
            companion = get(),
            backups = get(),
            paired = get(),
            client = get(),
            discovery = get(),
        )
    }
    single { BulkInsertHelper(get()) }
    single {
        tv.own.owntv.core.sync.ImportFinalizer(
            channelDao = get(),
            movieDao = get(),
            seriesDao = get(),
            db = get(),
            bulkInsertHelper = get(),
            metadataDao = get(),
            epgSourceStore = get(),
            settings = get(),
            epgSyncScheduler = get(),
            guideDefaults = { tv.own.owntv.core.epg.GuideDefaults.read(androidContext().assets) },
        )
    }
    // context, channelDao, movieDao, seriesDao, profileDao, favoriteDao, historyDao, progressDao,
    // contentOrderDao, customCategoryDao, seriesSortOrderDao, tombstoneDao, db
    single { UserDataResolver(androidContext(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    // The one place a user deletion is written: it records the tombstone local sync needs and does
    // the delete in the same transaction. db, favoriteDao, historyDao, progressDao, customCategoryDao, userData
    single { tv.own.owntv.core.backup.UserDataWriter(get(), get(), get(), get(), get(), get()) }
    // sourceDao, syncManager, userDataResolver, channelDao, movieDao, seriesDao, categoryDao
    single {
        SourceRepository(
            get(), get(), get(), get(), get(), get(), get(),
            playbackQuirkDao = get(), playbackPrefsDao = get(), recordingDao = get(), reminderDao = get(), customize = get(),
            releaseGuides = { get<tv.own.owntv.core.epg.PlaylistGuides>().release(it) },
        )
    }
    single {
        tv.own.owntv.core.epg.PlaylistGuides(get(), get(), get(), get(), get()) {
            tv.own.owntv.core.epg.GuideDefaults.read(androidContext().assets)
        }
    }
    // settings, sourceRepository, channelDao, movieDao, seriesDao
    single { tv.own.owntv.core.nav.NavVisibility(get(), get(), get(), get(), get(), get()) }
    single {
        SyncManager(
            context = androidContext(),
            sourceDao = get(),
            categoryDao = get(),
            channelDao = get(),
            movieDao = get(),
            seriesDao = get(),
            xtream = get(),
            m3u = get(),
            http = get(),
            bulkInsertHelper = get(),
            stalkerClient = get(),
            stalkerAuth = get(),
            activityTracker = get(),
            customize = get(),
            settings = get(),
            connectionLimits = get(),
            catalogBackfillDao = get(),
            catalogSyncScheduler = get(),
            catalogPriority = get(),
        )
    }
    // App-wide "sync running" signal for the shell status pill (every sync funnels through SyncManager).
    // Which VOD category the user is looking at, so the lazy-catalogue drain serves it first.
    single { tv.own.owntv.core.sync.CatalogPriority(get(), get()) }
    single { tv.own.owntv.core.sync.SyncActivityTracker() }
    // Same idea for EPG: EpgSyncWorker reports started/progress/finished here so the pill also reflects
    // guide/EPG downloads (manual resync from Settings, auto startup refresh, …).
    single { tv.own.owntv.core.sync.EpgActivityTracker() }
    single { tv.own.owntv.core.sync.TrendingActivityTracker() }
    // epgDao, httpClient, xtreamClient, channelDao, customize, settings, context, db, bulkInsertHelper
    single {
        EpgRepository(
            epgDao = get(),
            http = get(),
            xtream = get(),
            channelDao = get(),
            customize = get(),
            settings = get(),
            context = androidContext(),
            db = get(),
            bulkInsertHelper = get(),
            sourceDao = get(),
            stalkerEpg = get(),
            epgSources = get(),
            viewerFirst = get(),
        )
    }
    // seriesDao, sourceDao, xtreamClient, userDataResolver, stalkerClient, stalkerAuthManager
    single { SeriesRepository(get(), get(), get(), get(), get(), get()) }
    // sourceDao, movieDao, seriesDao, progressDao, categoryDao, profileDao, settings
    single { LauncherRecommendationPlanner(get(), get(), get(), get(), get(), get(), get()) }
    // planner, channelDao, movieDao, seriesDao, progressDao
    single { LauncherLaunchResolver(get(), get(), get(), get(), get(), get(), get()) }
    // context, channelDao, movieDao, seriesDao, progressDao, tvProviderProgramDao, customize, settings, localeStore
    single { TvHomeRepository(androidContext(), get(), get(), get(), get(), get(), get(), get(), get(), get(), LiveLogoPosterArt(androidContext(), get())) }
    // planner, resolver, tvHomeRepository
    single { LauncherIntegrationRepository(get(), get(), get()) }
    // Who currently holds a stream on which playlist. Multiview tiles and recordings spend the same
    // provider connections, so both count against one register.
    single { tv.own.owntv.core.live.OpenStreamRegistry() }
    // What the user is actually watching. Separate from the register above on purpose — see the
    // class doc: that one is the connection budget, this one is a playback signal.
    single { tv.own.owntv.core.live.WatchSession() }
    // Holds the automatic refreshes back while the app opens and while something plays.
    single { tv.own.owntv.core.live.ViewerFirst(get(), tv.own.owntv.core.live.StoredWaits(androidContext())) }
    // Files an earlier version saved. createdAtStart: what it left running has to be put away even when the
    // Recordings screen is never opened.
    single(createdAtStart = true) { EarlierDownloads(androidContext(), get()) }
    // Same idea as the sync trackers, for recordings: several can run at once, so the tracker keeps a
    // line per running recording rather than a single active one.
    single { tv.own.owntv.core.recording.RecordingActivityTracker() }
    // recordingDao, okHttpClient, sourceDao, streamUrlResolver, openStreamRegistry, settings,
    // connectivity (the metered check that turns "not over mobile data" into a MISSED row rather
    // than a silent wait), tracker
    single { tv.own.owntv.core.recording.RecordingGallery(androidContext(), get()) }
    single {
        val gallery = get<tv.own.owntv.core.recording.RecordingGallery>()
        tv.own.owntv.core.recording.RecordingEngine(
            androidContext(), get(), get(), get(), get(), get(), get(), get(), get(), get(), onFinished = gallery::recordingFinished,
        )
    }
    // context, recordingDao — the AlarmManager half. Exact alarms where the user allows them,
    // inexact plus a bigger head start where they do not.
    single { tv.own.owntv.core.recording.RecordingScheduler(androidContext(), get()) }
    // context, recordingDao, sourceDao, settings, openStreamRegistry, engine, scheduler,
    // channelDao + epgDao (series rules: "every showing of this title on this channel" has to read
    // the guide to find out what the showings are)
    // `createdAtStart` is the fix for a defect found on a real television: some manufacturers'
    // auto-start policies never deliver BOOT_COMPLETED to an app the user has not "allowed", so
    // RecordingBootReceiver simply does not run and a recording scheduled across a reboot is never
    // re-armed. Nothing in the app can make an OEM deliver that broadcast — but opening the app is
    // something the user does anyway, and `RecordingManager.init` already re-arms everything and
    // marks what was missed. Left lazy, that only happened once a screen that injects it was opened,
    // which on such a television could be never. Eager, every launch repairs the timers.
    //
    // Safe for a cold start: the constructor sets a flag and launches one background coroutine; the
    // only database read is `recordings` — a handful of rows — and it happens off the main thread.
    single(createdAtStart = true) {
        tv.own.owntv.core.recording.RecordingManager(
            androidContext(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(),
        )
    }
    // Programme reminders: context, reminderDao — then reminderDao, scheduler. Eager for the
    // same reason as RecordingManager: every launch re-arms, whether or not BOOT_COMPLETED arrived.
    single { tv.own.owntv.core.reminder.ReminderScheduler(androidContext(), get()) }
    single(createdAtStart = true) { tv.own.owntv.core.reminder.ReminderManager(get(), get()) }
    // profileDao, sourceDao, settings, customizationStore, userDataResolver, epgSourceStore,
    // forceMpvStore, vodEngineStore, db, metadataOverrideStore, metadataDao, openSubtitlesAuthStore,
    // backgroundsDir (same folder ingestBackgroundImage writes to — the .own container carries the wallpaper),
    // subtitlesDir (SubtitleRepository's shared cache — the container carries the subtitle files too)
    single {
        BackupManager(
            get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(),
            java.io.File(androidContext().filesDir, "backgrounds"),
            java.io.File(androidContext().filesDir, "subtitles"),
            get(),
            tv.own.owntv.core.backup.PhonePrefs(androidContext()),
        )
    }
    // profileDao, sourceDao, settings, launcherIntegration, openSubtitlesAccounts — creating,
    // editing, switching and deleting a profile, shared by both apps' profile gates.
    single { tv.own.owntv.core.profile.ProfileAvatarStore(androidContext()) }
    single { tv.own.owntv.core.profile.ProfileManager(get(), get(), get(), get(), get(), get()) }
    // context, okHttpClient — in-app updates from GitHub Releases, which hangs up on connections kept open
    single { UpdateManager(androidContext(), get<OkHttpClient>().withFreshConnections(), get()) }
    single { tv.own.owntv.core.update.ReleaseArchive(androidContext(), get<OkHttpClient>().withFreshConnections()) }
    single { CatalogSyncScheduler(androidContext()) }
    single { EpgSyncScheduler(androidContext()) }
    // settings, sourceRepository, profileDao, catalogSyncScheduler, epgSyncScheduler, epgSourceStore,
    // epgDao, importFinalizer, vodResort, guideAutoLink, viewerFirst — the Auto refresh settings, run by both apps on start and resume.
    single {
        val app = androidContext()
        tv.own.owntv.core.sync.AutoRefresh(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) {
            app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
        }
    }
    // settings, sourceDao, channelDao, catalogSyncScheduler, importFinalizer
    single { tv.own.owntv.core.sync.M3uVodResort(get(), get(), get(), get(), get()) }
    // profileDao, sourceDao, sourceRepository, backup, settings, connectivity, importFinalizer,
    // launcherIntegration, catalogSyncScheduler, stalkerAuth — onboarding: add a source, sync it,
    // undo it when it fails. Factory, not single: each wizard run owns its own state machine.
    factory { tv.own.owntv.core.setup.RestoredPlaylists(get(), get(), get()) }
    factory { tv.own.owntv.core.setup.SourceImporter(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
}
