import { isLibrary, ALL_PLAYLISTS } from "./state/playlists";
import { resumeMoment, SCRUB_FROM } from "./state/archiveResume";
import { leftArchive, type LeftArchive } from "./state/leftArchive";
import { openedAt } from "./views/archiveSeek";
import { Ticks } from "./views/Spinner";
import { lazyView, preloadViews } from "./views/lazyView";
import { Guard } from "./views/Guard";
import { loadMultiviewScreen, loadSearchView, loadSettingsSheet, loadSportView, loadVodDetails, loadVodPlayer, loadVodView, loadKinoView, loadGuideView, loadWizard, loadFilmClip } from "./views/screens";
import { useCallback, useEffect, useMemo, useRef, useState } from "preact/hooks";
import { archiveUrl, canRemind, canResume, clampTiles, nextEpisode, previousEpisode, openGrid, type Grid, type Episode, type Movie, type Show, hashPin, validPin, verifyPin, adultResetLeftAfter, ADULT_RESET_MS, ADULT_RESET_TICK_MS, type Channel, type Reminder } from "@skmate/core";
import type { Programme } from "@skmate/epg";
import { isCompact, Icon, installDpad, isBack, pagingDirection, Presence, setHaptics, useLayout, watchFrames, type IconName } from "@skmate/ui";
import { applyLanguage, loadLanguage, t, type Key } from "./i18n";
import { setSoundSetting, soundSettingChanged } from "./state/soundSetting";
import skLogo from "./assets/skmate-sk.png";
import { FAV_ORDER, followOrder, loadChannelOrder, saveChannelOrder } from "./state/channelOrder";
import { channelKey, favKey, loadFavorites, migrateFavorites, saveFavorites, toggle } from "./state/favorites";
import { type Look, withLook } from "./state/guideLook";
import { applyAll, DEFAULTS, liveSettingsFor, load, save, type Settings } from "./state/settings";
import { GuideContext } from "./state/GuideContext";
import { EditsContext, type EditsApi } from "./state/EditsContext";
import { RecentContext, type RecentApi } from "./state/RecentContext";
import { applyEdits, laterShift, editGuide, editKey, isAdultFor, loadEdits, patchEdit, followEdits, saveEdits, type ChannelEdits } from "./state/channelEdits";
import { followList } from "./state/followList";
import { usePictures } from "./state/logoPictures";
import { historyKey, historyResolver } from "./state/history";
import { findSeen, playlistOf } from "./state/seen";
import { markOf as tileMark, useHomeRow } from "./state/homeRow";
import { useHistory } from "./state/useHistory";
import { UiContext } from "./state/UiContext";
import { useGuide } from "./state/useGuide";
import { useUpdates } from "./state/useUpdates";
import { useReminders } from "./state/useReminders";
import { ProgrammeDialog, ReminderNote, ReminderPrompt } from "./views/Reminders";
import { desktop, useFullScreen, useRecordingEnd } from "./state/desktop";
import { Avatar, AvatarPicker } from "./views/AvatarPicker";
import { addProfile, firstBook, isLocked, loadBook, purgeProfile, removeProfile, renameProfile, saveBook, setAvatar, setKids, setPinHash, switchProfile, type ProfileBook } from "./state/scope";
import { usePlaylists } from "./state/usePlaylists";
import { Confirm } from "./views/Confirm";
import { PinDialog } from "./views/PinDialog";
import { UpdateDialog } from "./views/UpdateDialog";
import { Festive, festiveSeason } from "./views/Festive";
import { OLD_TV } from "./platform/oldTv";
import { QrDialog } from "./views/QrDialog";
import { RestoreLeft } from "./views/RestoreLeft";
import { TelegramWelcome } from "./views/TelegramWelcome";
import { PlaylistPicker } from "./views/PlaylistPicker";
// The wizard and the guide come later: the sheets they share with other screens keep their place in the cascade.
import "./views/textEntry.css";
import "./views/compact.css";
import "./views/explorer.css";
import { Terms } from "./views/Terms";
import type { WizardResult } from "./views/Wizard";
import { withWizardProfile } from "./views/wizardProfile";
import { openGuideAt } from "./state/guidePlace";
import { leftOn } from "./state/panelList";
import { LiveView, allListFor, keepPlayList, leavePlace, primeLive, rememberLivePlace, resumePlace, startsOnAll, startupList, turnPlaylist, type LiveEntry } from "./views/LiveView";
import { StageIcon, type StageIconName } from "./views/GroupIcon";
import { HomeStatus } from "./views/HomeStatus";
import { canExit, decodersOf, detectPlatform, exitApp, onExitKey } from "./platform";
import { SIcon } from "./views/SettingsKit";
import { prepareStreams } from "./state/streamLibrary";
import { watchWake } from "./state/wake";
import { setCategoriesPlaylist } from "./state/categories";
import { PlayerView } from "./views/PlayerView";
const SearchView = lazyView(loadSearchView);
import type { Page } from "./views/SettingsSheet";
const SettingsSheet = lazyView(loadSettingsSheet);
const SportView = lazyView(loadSportView);
const MultiviewScreen = lazyView(loadMultiviewScreen);
import { maxConnections } from "./state/connections";
import { episodeLabel } from "./views/episodeLabel";
const VodDetails = lazyView(loadVodDetails);
const VodPlayer = lazyView(loadVodPlayer);
const VodView = lazyView(loadVodView);
const KinoView = lazyView(loadKinoView);
const Wizard = lazyView(loadWizard);
const GuideView = lazyView(loadGuideView);
import { vodKindsOf, fromEntries, vodSourceOf } from "./state/library";
import { useCinema } from "./state/useCinema";
import { FILMS, isFilmId, joinSources, useFilms } from "./state/films";
import { continueWatching, loadProgress, migrateStoredProgress, progressKey, saveProgress, setWatched, type Progress } from "./state/progress";
import { filmMarkOf, isMarked, loadFilmMarks, markedOf, toggleFilmMark } from "./state/filmMarks";
import { cacheGet } from "./state/fetchPlaylist";
import { isStalker, loadStore } from "./state/playlists";
import { markOf, playlistMarks } from "./state/playlistMark";
import { parseM3U, warmMirrors, xtreamAccount } from "@skmate/core";
import { forgetPlace, loadPlace, savePlace } from "./state/place";
import { mayStartPlaying, startStood, START_SAFE_MS } from "./state/bootGuard";
import { note as journalNote } from "./state/journal";
import { warmNameIndex } from "./state/nameIndex";
import { DrmGate } from "./drm/DrmGate";
import type { VodSource } from "./state/library";
import { factsBy } from "./state/filmFacts";
import { isClip, clipOf, HERE, begunOnce, isKino, kinoNews, kinoSource, playsHere, stillOf, useKinoOff, type KinoItem } from "./state/kino";
import { clipQueue } from "./state/clipQueue";
import { focusLost, settingsRow } from "./platform/giveBack";
import { channelStopsUnder } from "./platform/look";
import { busy, forgetRough, motionRough, motionRun, watchOpenings } from "./platform/smooth";
import { lookTube, pictureOn, useSitesHere, whenCalm } from "./state/rutube";
import { tryRutube } from "./state/kino";
const FilmClip = lazyView(loadFilmClip);
import { talkOf } from "./views/clips";
import { kinoWords } from "./views/kinoWords";
import { ALL_FILLED, hasSport, isShown, savedFilled, saveFilled, type Filled } from "./state/sections";

type Section = "kino" | "live" | "movies" | "series" | "guide" | "sport" | "search";
const SECTIONS: readonly Section[] = ["kino", "live", "movies", "series", "guide", "sport", "search"];
/**
 * The side menu (Android StageRail.kt, TV-box look): Home (the channels), Sport, Guide, Search, then the gear
 * (Settings, as a sheet). Films, series and downloads are not in the TV-box menu (StageRail.kt TvBoxHiddenSections).
 */
const NAV: Array<[Section, StageIconName, Key]> = [
  ["live", "home", "homeNavHome"],
  ["sport", "sports", "homeNavSport"],
  ["guide", "epg", "homeNavGuide"],
  ["search", "search", "homeNavSearch"],
];
/**
 * Films and series in the menu, after Sport: the TV-box menu hid them and a synced library could be reached only
 * through Search (#1729, #1623).
 */
const VOD_NAV: Array<[Section, StageIconName, Key]> = [
  ["movies", "movies", "sa_common_nav_movies"],
  ["series", "series", "sa_common_nav_series"],
];
/** The film hall stands by Search on every device, whatever the playlist holds. */
const KINO_NAV: [Section, StageIconName, Key] = ["kino", "kino", "sa_common_nav_movies"];
const FULL_NAV = [NAV[0]!, NAV[1]!, ...VOD_NAV, NAV[2]!, KINO_NAV, NAV[3]!];
/** Films and series are inside the film hall, under its one item; the viewer may have their own two back. */
const navWith = (has: Filled, always: boolean, apart: boolean) => FULL_NAV.filter(([id]) => (apart || (id !== "movies" && id !== "series")) && isShown(id, has, always))
  // Alone it wears the films' own mark; beside Films, which has it, that of a hall.
  .map((x): (typeof FULL_NAV)[number] => (x[0] === "kino" && !apart ? [x[0], "movies", x[2]] : x));
/** A second Back on the channels screen within this leaves the app (OwnTVShell.kt ExitBackWindowMs). */
const kinoHall = kinoSource();
const EXIT_BACK_MS = 2000;
/** A sleep this long means the TV was switched off: on power-on the app starts over (see the wake effect). */
const TV_OFF_MS = 10 * 60_000;

// Leaving the app on the second Back is platform/index.ts exitApp: Tizen exits, webOS calls platformBack (a store rule).

/** sessionStorage: the profile just opened with its PIN, so the restart that follows does not ask again. */
const UNLOCKED_KEY = "skmate.unlocked";
/** The PIN that opens adult categories on a profile without one of its own (Android AdultLock.DEFAULT_PIN). */
const ADULT_DEFAULT_PIN = "0000";
/** Stands in for the channel list while it is still being read: the guide starts only on the whole list. */
const NO_CHANNELS: Channel[] = [];

/** A film's or a show's page; [under]: the page it was opened from, which Back returns to. */
interface OpenedFilm { item: Movie | Show; kind: "movie" | "series"; under?: OpenedFilm | undefined }
const filmsOpened = (top: OpenedFilm | null): OpenedFilm[] => { const out: OpenedFilm[] = []; for (let d: OpenedFilm | null | undefined = top; d; d = d.under) out.unshift(d); return out; };

export function App() {
  // settings functions (Android): «Прямой эфир открывается в виде» Телегид = Live TV is drawn as the guide
  // (OwnTVShell.kt liveMode EpgScreen); [guideAsLive] tells that guide from the menu's own Guide.
  // After the app reloaded itself it comes back where it was (state/place.ts), else it opens as set.
  const [place] = useState(() => {
    const p = loadPlace();
    return p && SECTIONS.includes(p.section as Section) ? p : null;
  });
  const [section, setSection] = useState<Section>(() => (place ? (place.section as Section) : load().liveOpensIn === "guide" && load().startup !== "favorites" ? "guide" : "live"));
  const [guideAsLive, setGuideAsLive] = useState(() => (place ? place.guideAsLive : section === "guide"));
  // `archive`: a past programme played from the provider's recording instead of the live stream.
  const [playing, setPlaying] = useState<{ list: readonly Channel[]; index: number; archive?: { programme: Programme; url: string } } | null>(null);
  // A film or an episode full screen, and the card it was opened from.
  const [vodPlay, setVodPlay] = useState<{
    key: string; title: string; subtitle?: string; url: string; headers?: Record<string, string>; startMs: number;
    meta: Omit<Progress, "positionMs" | "durationMs" | "at">; next?: { label: string; pic?: string | undefined; as?: "episode" | "part" | "show" | "list" | undefined; play: () => void } | null; prev?: { label: string; pic?: string | undefined; play: () => void } | null;
    episodes?: Episode[];
    /** A trailer over its film's page: it keeps no place, and one that does not open gives way to the next of [rest]. */
    trailer?: { rest: readonly string[] };
  } | null>(null);
  // The multiview: several live channels on one screen; the provider's connection limit comes with it.
  const [multiview, setMultiview] = useState<{ grid: Grid; limit: number } | null>(null);
  const openMultiview = (c: Channel) => {
    // Said before a channel is picked for the other half: that half stayed empty (#5427, #5465).
    if (decodersOf(detectPlatform()) < 2) { setFlash({ icon: "info", text: t("tbMvDecoder") }); return; }
    const max = clampTiles(settings.multiviewTiles);
    setPlaying(null);
    setMultiview({ grid: openGrid(c, max), limit: 0 });
    void maxConnections(pl.active?.url ?? "").then((limit) => setMultiview((cur) => (cur ? { ...cur, limit } : cur)));
  };
  const [details, setDetails] = useState<OpenedFilm | null>(null);
  const [settings, setSettings] = useState<Settings>(load);
  // settings functions (Android): where the channels screen starts (Запуск приложения › Избранное; Просмотр и списки
  // › the last category and channel), set before it is first drawn.
  useState(() => {
    primeLive({ favorites: settings.startup === "favorites", rememberGroup: !!settings.browseLastCat[0], rememberItem: !!settings.browseLastItem[0] });
    return 0;
  });
  const [throttled, setThrottled] = useState(motionRough);
  const [favorites, setFavorites] = useState<Set<string>>(loadFavorites);
  const [deleting, setDeleting] = useState<string | null>(null);
  const [resetting, setResetting] = useState(false);
  const [book, setBook] = useState<ProfileBook | null>(loadBook);
  const [deletingProfile, setDeletingProfile] = useState<string | null>(null);
  // A PIN asked for something (switching to a locked profile, changing the lock); null when none is asked.
  const [pinAsk, setPinAsk] = useState<{ title: string; hint?: string; check: (pin: string) => boolean; onDone: (pin: string) => void; forgot?: () => void } | null>(null);
  // A locked profile opens with its PIN, as on Android; a switch that was just unlocked is not asked twice.
  const [unlocked, setUnlocked] = useState(() => {
    const b = loadBook();
    const active = b?.profiles.find((p) => p.id === b.activeId);
    let just = false;
    try { just = sessionStorage.getItem(UNLOCKED_KEY) === b?.activeId; sessionStorage.removeItem(UNLOCKED_KEY); } catch { /* asked again */ }
    return !isLocked(active) || (just && !active?.pinLost);
  });
  /** The lock screen of a profile whose PIN the copy did not have: the new PIN typed once, to be repeated. */
  const [gatePin, setGatePin] = useState<string | null>(null);
  const [picking, setPicking] = useState(false);
  // The avatar picker: long OK on the menu's avatar (Android StageRail.kt onPickAvatar). `avatarHold` times that press.
  const [pickingAvatar, setPickingAvatar] = useState(false);
  const avatarHold = useRef<ReturnType<typeof setTimeout> | null>(null);
  // A programme still to come, picked in the guide or the search: watch its channel or set a reminder.
  const [upcoming, setUpcoming] = useState<{ channel: Channel; programme: Programme; list: readonly Channel[] } | null>(null);
  const [note, setNote] = useState<Reminder | null>(null);
  const [qr, setQr] = useState<{ name: string; address: string } | null>(null);
  // The side menu comes and goes by its classes alone. Kept as a state of the app it drew every screen again, the channels
  // and the categories too, before the menu's first frame. A drawing for another reason writes the same classes.
  const railOpen = useRef(false);
  const page = useRef<HTMLElement>(null), railBox = useRef<HTMLElement>(null), railAway = useRef<HTMLDivElement>(null);
  /** What else follows the menu; said anew at every drawing. */
  const railMoved = useRef<() => void>(() => undefined);
  const setRail = (open: boolean) => {
    if (railOpen.current === open) return;
    railOpen.current = open;
    const put = (el: HTMLElement | null, name: string, on: boolean) => { if (on) el?.classList.add(name); else el?.classList.remove(name); };
    put(page.current, "menu-pushed", open); put(railBox.current, "open", open); put(railAway.current, "off", !open);
    // The bar of a tablet (it has nothing beside it) is never out of sight.
    if (!railAway.current || open) railBox.current?.removeAttribute("data-collapsed"); else railBox.current?.setAttribute("data-collapsed", "");
    railMoved.current();
  };
  // The pointer may only pass by: moved away, the menu closes when nothing has asked for it for a moment. The remote,
  // a press beside it and a place chosen close it [now].
  const railTimer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  const setRailOpen = (open: boolean, now = false) => {
    clearTimeout(railTimer.current);
    if (open || now) setRail(open); else railTimer.current = setTimeout(() => setRail(false), 260);
  };
  // The channels screen's way in from the side menu (its open categories, else the channel row): see LiveView.
  const liveEntry = useRef<LiveEntry | null>(null);
  // "Press Back again to exit" (OwnTVShell.kt): when the first Back on the channels screen was pressed.
  const [backAt, setBackAt] = useState(0);
  useEffect(() => { if (!backAt) return; const id = setTimeout(() => setBackAt(0), EXIT_BACK_MS); return () => clearTimeout(id); }, [backAt]);
  const [redo, setRedo] = useState(false);
  const [sheet, setSheet] = useState(() => place?.sheet != null);
  // Read by the menu's focus entry in the very event that closes the sheet, before the screen is drawn again.
  const sheetRef = useRef(false);
  sheetRef.current = sheet;
  /** The settings were opened from the side menu: closed, they give the focus to the screen, not back to the menu. */
  const sheetFromRail = useRef(true);
  /** The row of the settings focused last: where the side menu over them gives the focus back. */
  const sheetRow = useRef<HTMLElement | null>(null);
  // The settings close the moment focus lands on the screen or the picture behind them (a dialog over them keeps them open).
  useEffect(() => {
    if (!sheet) return;
    sheetRow.current = null;
    const away = (e: FocusEvent) => {
      const el = e.target as HTMLElement | null;
      if (!el || !el.dataset || !el.dataset.focus) return;
      if (el.closest(".st-sheet-body")) sheetRow.current = el;
      if (el.closest(".st-sheet-layer, [data-modal], .tb-rail")) return;
      if (!document.querySelector(".st-sheet-layer")) return; // the settings are still loading: the list under them took its first focus
      sheetRef.current = false;
      setSheet(false);
    };
    document.addEventListener("focusin", away);
    return () => document.removeEventListener("focusin", away);
  }, [sheet]);
  const full = useFullScreen();
  // Compact (tablet, phone): the menu is a bar that is always there, at the bottom in portrait and at the side in landscape.
  const { compact, orient } = useLayout();
  const bottomBar = compact && orient === "portrait";
  // Updates wait for the picture to end: nothing interrupts a channel.
  const update = useUpdates({ auto: settings.autoUpdate, onStart: settings.updateOnStart, every: settings.updateEvery, window: settings.updateWindow }, playing !== null || vodPlay !== null || multiview !== null);
  const [sheetPage, setSheetPage] = useState<Page | null>(() => (place?.sheet ? (place.sheet as Page) : null));
  useEffect(() => { savePlace({ section, guideAsLive, sheet: sheet ? sheetPage ?? "" : null }); }, [section, guideAsLive, sheet, sheetPage]);
  // Where an open settings section came from, so one step back returns there: the menu, the channel screen, or the
  // playlist picker ("Manage playlists"), never somewhere the viewer has not been.
  const [sheetFrom, setSheetFrom] = useState<"menu" | "screen" | "picker">("menu");
  const openSheet = (page: Page | null, from: "menu" | "screen" | "picker") => {
    sheetFromRail.current = !isCompact() && !!document.activeElement?.closest(".tb-rail");
    setSheetFrom(from); setSheetPage(page); setSheet(true);
  };
  const sheetBack = () => {
    if (!sheetPage || sheetFrom === "screen") { setSheet(false); return; }
    if (sheetFrom === "picker") { setSheet(false); setSheetFrom("menu"); setPicking(true); return; }
    setSheetPage(null);
  };
  // Once, before the playlist is read from its link again: what was kept by a channel's old id (its place in the
  // list) is moved to its lasting id through the copy kept on this device (2.6.9).
  useState(() => {
    const st = loadStore();
    migrateStoredProgress(st.list.map((x) => ({ id: x.id, m3u: !xtreamAccount(x.url) && !isStalker(x.url) })),
      (pid) => { const text = cacheGet(pid); return text ? parseM3U(text) : null; });
    return 0;
  });
  const pl = usePlaylists(settings.plEvery);
  turnPlaylist(pl.active?.id ?? null);
  // With every playlist shown at once, the playlist each search result comes from (Android 2.8.3).
  const marks = useMemo(() => playlistMarks(pl.lives, pl.active?.id === ALL_PLAYLISTS), [pl.lives, pl.active?.id]);
  const rem = useReminders();
  // The reminder whose moment has come first; asked about only in the "ask" mode, and never over the lock screen.
  const firstDue = rem.due[0] ?? null;
  // Not before the playlist is in: Watch could not find the channel yet.
  const prompt = unlocked && pl.loaded && settings.reminderMode === "ask" ? firstDue : null;
  // The channel menu's own changes (Android: rename, own logo, hide, guide of another channel, guide shift, 18+).
  const [edits, setEdits] = useState<ChannelEdits>(loadEdits);
  const later = useMemo(() => laterShift(edits, pl.channels), [edits, pl.channels]);
  const guide = useGuide(pl.loaded ? pl.channels : NO_CHANNELS, pl.active, pl.headerGuides, settings, later);
  // The playlist was read again and changed (or "Update now"): the guide follows it (#668).
  useEffect(() => { if (pl.renewed > 0) void guide.sync(false, false, true); }, [pl.renewed]);
  applyLanguage(settings.language); // before anything is drawn: the whole screen speaks one language
  setSoundSetting(settings.audioLang);
  useEffect(() => { soundSettingChanged(); }, [settings.audioLang, settings.language]);
  // Another language chosen: its table is fetched, then the screen is drawn again in it.
  const [langReady, setLangReady] = useState(0);
  // Settings › vibration (and a profile or a reset that changes it) reaches the phone's buzz at once.
  useEffect(() => { setHaptics(settings.haptics !== false); }, [settings.haptics]);
  useEffect(() => { factsBy(settings); }, [settings.metadataOn, settings.tmdbKey, settings.tmdbLanguage]);
  // The rarely opened screens are separate chunks; fetch them quietly once the start has settled.
  useEffect(() => { preloadViews([GuideView, SettingsSheet, SearchView, VodView, VodDetails, VodPlayer, SportView, MultiviewScreen]); }, []);
  useEffect(() => { void loadLanguage(settings.language).then((other) => { if (other) setLangReady((n) => n + 1); }); }, [settings.language]);

  useEffect(() => { applyAll(settings, throttled); save(settings); }, [settings, throttled]);
  // The animations are watched only where the device decides; what was found is seen when the app is opened again.
  useEffect(() => watchOpenings(() => setThrottled(motionRough())), []);
  const motionWas = useRef(settings.motion);
  useEffect(() => {
    const asked = settings.motion === "auto" && motionWas.current !== "auto";
    motionWas.current = settings.motion;
    if (asked) { forgetRough(); setThrottled(false); }
    if (settings.motion !== "auto" || (throttled && !asked)) return;
    return watchFrames(motionRun);
  }, [settings.motion, throttled]);
  // The pointer near the left edge brings the menu out, as Left does for the remote; away from it, it goes again.
  useEffect(() => {
    const onMove = (e: MouseEvent) => {
      if (e.movementX === 0 && e.movementY === 0) return;
      const nav = document.querySelector(".tb-rail");
      const inside = nav?.contains(document.activeElement);
      if (e.clientX < 24) setRailOpen(true);
      else if (e.clientX > 120 && !inside) setRailOpen(false);
    };
    document.addEventListener("mousemove", onMove, { passive: true });
    return () => document.removeEventListener("mousemove", onMove);
  }, []);
  useEffect(() => { saveFavorites(favorites); }, [favorites]);
  // Favourites saved by the tvg-id alone move to the channel they stood for (2.6.2), once the playlist is in.
  // Once the whole list is in (not again for each part of it shown while a stored copy is read).
  useEffect(() => { 
    if (!pl.loaded) return;
    const moved = new Map<string, string>();
    const next = migrateFavorites(favorites, pl.channels, moved, pl.store.activeId);
    if (!next) return;
    // Their order goes with them, before the screens read it again.
    const order = loadChannelOrder(), favs = followOrder(order[FAV_ORDER], moved);
    if (favs && favs !== order[FAV_ORDER]) saveChannelOrder({ ...order, [FAV_ORDER]: [...favs] });
    setFavorites(next);
  }, [pl.channels, pl.loaded]);
  // ◀ with nothing further left on the screen opens the side menu, however the screen was entered (OwnTVShell.kt: the
  // content box's onKeyEvent calls focusRail when moveFocus(Left) fails). Seen after every other handler had its turn:
  // one that took the key stops it, and the D-pad that found a place moved the focus.
  useEffect(() => {
    let before: Element | null = null;
    const isLeft = (e: KeyboardEvent) => e.key === "ArrowLeft" || e.keyCode === 37;
    const early = (e: KeyboardEvent) => { if (isLeft(e)) before = document.activeElement; };
    const late = (e: KeyboardEvent) => {
      if (!isLeft(e) || document.activeElement !== before || !before) return;
      if (before instanceof HTMLInputElement) return;
      // 2.5.9: ◀ on the settings sheet's own rows opens the menu too, the sheet staying where it is; a dialog or an
      // editor over the sheet keeps ◀ for itself.
      const sheetLayer = before.closest(".st-sheet-layer");
      const onSheet = !!sheetLayer && !!before.closest(".st-sheet-body") && (() => { const m = document.querySelectorAll("[data-modal]"); return m[m.length - 1] === sheetLayer; })();
      if (!onSheet && (!before.closest(".content") || document.querySelector("[data-modal]"))) return;
      document.querySelector<HTMLElement>(".tb-rail [data-focus]")?.focus(); // the menu puts it on the open place
    };
    // ▶ from the menu while the settings sheet is still open goes back into the sheet, on the row it was left from,
    // never to the screen under it (#937: "◀ then ▶ in the settings and the remote goes wild").
    const back = (e: KeyboardEvent) => {
      if (!(e.key === "ArrowRight" || e.keyCode === 39) || !document.activeElement?.closest(".tb-rail")) return;
      const row = settingsRow(sheetRow.current);
      if (!row) return;
      e.preventDefault(); e.stopPropagation();
      row.focus();
    };
    window.addEventListener("keydown", early, true);
    window.addEventListener("keydown", back, true);
    window.addEventListener("keydown", late);
    return () => { window.removeEventListener("keydown", early, true); window.removeEventListener("keydown", back, true); window.removeEventListener("keydown", late); };
  }, []);
  // The stage never scrolls: focusing a control of a panel still on its way in makes the browser scroll the stage to
  // show it, which would leave the whole screen shifted once the panel is there.
  useEffect(() => {
    const stage = document.getElementById("app");
    if (!stage) return;
    const pin = () => { if (stage.scrollTop || stage.scrollLeft) { stage.scrollTop = 0; stage.scrollLeft = 0; } };
    stage.addEventListener("scroll", pin, { passive: true });
    return () => stage.removeEventListener("scroll", pin);
  }, []);

  // Exit on the remote closes the settings whole, from any of their pages; elsewhere it leaves the app.
  useEffect(() => { onExitKey(sheet ? () => { setSheet(false); return true; } : null); return () => onExitKey(null); }, [sheet]);

  // Back: dialog → closes, player → list, any section but the first → the first, in the first → leave the app to the TV.
  useEffect(() => installDpad(() => {
    if (!unlocked) return exitApp(); // the lock screen: Back leaves the app (Android ProfileGate has no Back handler)
    if (prompt) { rem.remove(prompt); return true; }
    if (upcoming) { setUpcoming(null); return true; }
    if (pinAsk) { setPinAsk(null); return true; }
    if (deleting) { setDeleting(null); return true; }
    if (resetting) { setResetting(false); return true; }
    if (qr) { setQr(null); return true; }
    if (deletingProfile) { setDeletingProfile(null); return true; }
    if (picking) { setPicking(false); return true; }
    if (pickingAvatar) { setPickingAvatar(false); setTimeout(() => document.querySelector<HTMLElement>('.tb-rail [data-focus="nav-profile"]')?.focus(), 0); return true; }
    if (multiview) return true; // the multiview takes Back itself
    // The side menu lies over all that follows: Back closes it first, the focus goes back to the screen (OwnTVShell.kt closeMenuToContent).
    if (document.activeElement?.closest(".tb-rail")) { closeMenuToContent(); return true; }
    if (details) { setDetails(details.under ?? null); return true; }
    if (sheet) { sheetBack(); return true; }
    if (playing) { exitPlayer(); return true; }
    // Opened from the picture: back to it, the same channel or the recording at its minute (#6501).
    if (fromAir.current === section) { backToWatched.current(); underAir(); return true; }
    // Live TV shown as the guide: Back turns it into the list and keeps that (EpgScreen.kt TV-box setLiveView(LIST)).
    // Only for this visit: written down, Back undid the grid the viewer had chosen (#6843).
    if (section === "guide" && guideAsLive) { setGuideAsLive(false); setSection("live"); return true; }
    // The guide goes back to the menu it was opened from; any other place to the channels.
    if (section === "guide") { focusRail(); return true; }
    if (section !== "live") { setSection("live"); return true; }
    // The channels: a first Back goes back into what was being watched (#5536), a second within 2 s leaves the app.
    if (Date.now() - backAt < EXIT_BACK_MS) return exitApp();
    setBackAt(Date.now());
    // A phone only says so: its Back led into the player and out of it for ever. So does a viewer who wants it as before (#5997).
    if (settings.backToLive && !isCompact()) backToWatched.current();
    return true;
  }, () => { exitApp(); /* Back held about a second closes the app (MainActivity.kt:66-75) */ }), [backAt, unlocked, prompt, upcoming, pinAsk, deleting, resetting, qr, deletingProfile, picking, pickingAvatar, details, multiview, sheet, sheetPage, sheetFrom, playing, section, guideAsLive, settings.backToLive]);

  // Whether Back has something to do here besides windows and players: platform/webBack.ts asks, Media Station X closes the
  // app on a Back nobody waits for. From the menu over the guide it leaves: there Back would only go round.
  const sayBack = () => {
    const out = railOpen.current, on = unlocked && (multiview !== null || (section === "guide" ? !out : section !== "live" || out));
    if (on === document.documentElement.hasAttribute("data-back")) return; // every write to the root costs a slow TV its styles anew
    if (on) document.documentElement.setAttribute("data-back", ""); else document.documentElement.removeAttribute("data-back");
  };
  useEffect(sayBack, [unlocked, multiview !== null, section]);
  railMoved.current = () => {
    sayBack();
    // Out for a pointer, the menu brings the categories to be pressed; the remote comes to it from them.
    if (railOpen.current && !document.activeElement?.closest(".tb-rail") && document.querySelector("main.content.home-on:not(.sheet-open)")) liveEntry.current?.showBeside();
  };

  // The second Back of the two comes to the player that the first one opened: before the player's own answer to it.
  useEffect(() => {
    if (!backAt || !playing) return;
    const onKey = (e: KeyboardEvent) => { if (isBack(e) && !e.repeat) { e.preventDefault(); e.stopImmediatePropagation(); exitApp(); } };
    window.addEventListener("keydown", onKey, true);
    return () => window.removeEventListener("keydown", onKey, true);
  }, [backAt, playing !== null]);
  /** What the player was left on in this run, with the moment of a recording. */
  const watched = useRef<{ channel: Channel; list: readonly Channel[]; at: number | null } | null>(null);
  const backToWatched = useRef<() => boolean>(() => false);

  // The recording left for the channel list: it plays on in the preview there, and OK on its channel goes back into it
  // (it opened live, the place lost: #4620). Any other channel opened, or this one asked for live, forgets it.
  const [left, setLeft] = useState<LeftArchive | null>(null);
  const moment = useRef<(() => number | null) | null>(null);
  const drmOn = useRef(false);
  // The Lite version was just picked: it is shown at once, not from under the settings.
  const lite = settings.design === "drm", wasLite = useRef(lite);
  useEffect(() => { if (lite && !wasLite.current) setSheet(false); wasLite.current = lite; }, [lite]);
  const drmFrom = useRef<number | null>(null);
  const openLeft = (list: readonly Channel[], at: number) => {
    const back = left && leftArchive(left.channel, editedGuide.of(left.channel.id), at);
    if (!left || !back) { if (left) open(left.channel, list); return; }
    setLeft(null);
    setPlaying({ list, index: Math.max(0, list.findIndex((x) => x.id === back.channel.id)), archive: { programme: back.programme, url: back.url } });
  };
  const openHere = (c: Channel, list: readonly Channel[]) => {
    setLeft(null);
    keepPlayList(c, list, channels, favorites, recents);
    setPlaying({ list, index: Math.max(0, list.findIndex((x) => x.id === c.id)) });
  };
  // A note at the top that goes by itself: a recording saved, an external player that did not start.
  const [flash, setFlash] = useState<{ icon: IconName; text: string } | null>(null);
  // The TV's shell moved to a new build over the air (platform/shell): told once, then forgotten (2.7.1).
  useEffect(() => {
    // The shell (fixed in the installed package) looks for an update this long after start: 45 s was too late for a
    // viewer who opens the app for a minute (#923, #934), the update never came. Read by the shell from 2.7.1 on.
    try { localStorage.setItem("skmate.ota.checkAfter", "8000"); } catch { /* storage off */ }
    let v: string | null = null;
    try { v = localStorage.getItem("skmate.ota.updated"); if (v) localStorage.removeItem("skmate.ota.updated"); } catch { /* none */ }
    // A rebuild of the same version came quietly: told once per version, not at every rebuild.
    try { if (v && localStorage.getItem("skmate.ota.told") === v) v = null; else if (v) localStorage.setItem("skmate.ota.told", v); } catch { /* none */ }
    if (v) setTimeout(() => setFlash({ icon: "refresh", text: t("otaUpdated", { v: v! }) }), 1500);
  }, []);
  useEffect(() => { if (!flash) return; const id = setTimeout(() => setFlash(null), 5000); return () => clearTimeout(id); }, [flash]);
  // A playlist that has just loaded after being added from the settings: say so, and take the viewer to the channels.
  const wasLoading = useRef(false);
  useEffect(() => {
    const loading = pl.status.kind === "loading";
    if (wasLoading.current && !loading) {
      if (pl.status.kind === "idle" && pl.channels.length > 0 && sheet && sheetPage === "playlists") {
        const lib = !!pl.active && isLibrary(pl.active);
        setFlash({ icon: lib ? "movies" : "playlist", text: `${pl.active?.name ?? ""} · ${lib ? kinoWords().title : t("channelsCount", { n: pl.channels.length })}` });
        setSheet(false);
        if (lib) goTo("kino");
      }
    }
    wasLoading.current = loading;
  }, [pl.status.kind]);
  // After it: "so many channels" is not what is said of a list that came empty and left the old ones standing.
  useEffect(() => { if (pl.cameEmpty > 0) setFlash({ icon: "warning", text: t("playlistErrEmpty") }); }, [pl.cameEmpty]);
  const recEnd = useRecordingEnd();
  useEffect(() => {
    const e = recEnd.end;
    if (!e) return;
    const name = e.path ? e.path.split(/[\\/]/).pop() ?? "" : "";
    setFlash(e.state === "done" && e.bytes > 0 ? { icon: "folder", text: t("recSaved", { name }) } : { icon: "warning", text: t("recFailed") });
    recEnd.clear();
  }, [recEnd.end]);
  // The Windows app with an external player chosen: the channel goes to VLC or mpv, as Android's external player;
  // if that player does not start, the channel plays here after all.
  const open = (c: Channel, list: readonly Channel[]) => {
    const app = desktop();
    if (!app || settings.externalPlayer === "off") { openHere(c, list); return; }
    const player = settings.externalPlayer;
    app.openInPlayer(player, c.url, c.name, c.headers ?? {}).then((ok) => {
      if (ok) seen.push(c);
      else { setFlash({ icon: "warning", text: t("externalFailed", { player: player === "vlc" ? "VLC" : "mpv" }) }); openHere(c, list); }
    }, () => openHere(c, list));
  };
  /** A past programme: its recording when the channel keeps one, else the channel live. */
  const openArchive = (c: Channel, p: Programme, list: readonly Channel[]) => {
    // The same programme left part way: it carries on from that minute (state/archiveResume.ts).
    const from = resumeMoment(c.id, p);
    const resumed = from > p.start ? archiveUrl(c, from, p.stop) : null;
    if (resumed !== null) SCRUB_FROM.set(resumed, openedAt(resumed, from));
    const url = resumed ?? archiveUrl(c, p.start, p.stop);
    if (url === null) { open(c, list); return; }
    setLeft(null);
    setPlaying({ list, index: Math.max(0, list.findIndex((x) => x.id === c.id)), archive: { programme: p, url } });
  };
  const exitPlayer = () => {
    const on = playing?.list[playing.index];
    if (on) leavePlace(on, channels, favorites, recents);
    const at = playing?.archive ? moment.current?.() ?? null : null;
    setLeft(on && at !== null ? leftArchive(on, editedGuide.of(on.id), at) : null);
    leftOn.id = on?.id ?? null;
    if (on && playing) watched.current = { channel: on, list: playing.list, at };
    // At once: the picture stands full screen until the list is drawn, and goes on in its window. Faded out first, it
    // left the TV's empty plane on the screen, black, for as long as the list took to be made (#5696).
    setPlaying(null);
  };
  /** The screen opened from the full-screen picture: Back on it is Back to the picture (#6501). */
  const fromAir = useRef<Section | null>(null);
  /** A channel plays again: the channels screen stands under it, not the guide or the search it came from. */
  const underAir = () => {
    if (fromAir.current === null) return;
    fromAir.current = null;
    const asGuide = settings.liveOpensIn === "guide";
    setGuideAsLive(asGuide);
    setSection(asGuide ? "guide" : "live");
  };
  // A channel found in the search: out of it is back to what was found, as from the menu's search and on Android.
  useEffect(() => { if (!playing) return; if (fromAir.current === "search") fromAir.current = null; else underAir(); }, [playing !== null]);
  backToWatched.current = () => {
    const w = watched.current;
    // What goes on in the picture beside the list comes first: the recording at its minute, or the channel put there.
    if (!w || !channels.some((c) => c.id === w.channel.id) ) return false;
    if (liveEntry.current?.back()) return true;
    const rec = w.at !== null ? leftArchive(w.channel, editedGuide.of(w.channel.id), w.at) : null;
    if (!rec) { open(w.channel, w.list); return true; }
    setLeft(null);
    setPlaying({ list: w.list, index: Math.max(0, w.list.findIndex((x) => x.id === w.channel.id)), archive: { programme: rec.programme, url: rec.url } });
    return true;
  };
  const me = book?.profiles.find((x) => x.id === book.activeId);
  // Мой профиль › 18+: off by default. Turned on, it asks for its own PIN once; adult groups and channels (their words, or
  // the viewer's own marks from a channel's menu) are then hidden on every profile until that PIN opens them for this run.
  // A kids profile never sees them.
  const [adultOpen, setAdultOpen] = useState(false);
  const adultLocked = settings.adultLock && !adultOpen;
  const hideAdult = !!me?.kids || adultLocked;
  // A lock from before it had a PIN of its own (an old backup) still opens with the profile's PIN, or 0000 without one.
  const adultPinOk = (pin: string) => (settings.adultPin ? verifyPin(pin, settings.adultPin) : me?.pinHash ? verifyPin(pin, me.pinHash) : pin === ADULT_DEFAULT_PIN);
  const [adultForgot, setAdultForgot] = useState(false);
  const askAdultPin = (then: () => void) => setPinAsk({
    title: t("sa_live_adult_pin_title"), hint: t(settings.adultPin ? "adultPinHint" : "sa_live_adult_open_hint"), check: adultPinOk, forgot: settings.adultPin ? () => { setPinAsk(null); setAdultForgot(true); } : undefined,
    // The right PIN also stops a reset someone started: the one who knows it is here.
    onDone: () => { setPinAsk(null); if (settings.adultResetLeft !== undefined) setSettings((cur) => ({ ...cur, adultResetLeft: undefined })); then(); },
  });
  /** A new 18+ PIN, typed twice. */
  const askNewAdultPin = (then: (hash: string) => void) => setPinAsk({
    title: t("adultPinNew"), hint: t("adultPinNewHint"), check: validPin, onDone: (first) => setPinAsk({
      title: t("pinRepeat"), check: (again) => again === first, onDone: () => { setPinAsk(null); then(hashPin(first)); },
    }),
  });
  /** Каналы › Ещё › «Показать / Скрыть взрослые каналы». */
  const toggleAdult = () => { if (adultLocked) askAdultPin(() => setAdultOpen(true)); else setAdultOpen(false); };
  /** Мой профиль › «Скрывать 18+»: on asks for the PIN the first time; off always takes it. */
  const toggleAdultLock = () => {
    if (settings.adultLock) askAdultPin(() => { setAdultOpen(false); setSettings((cur) => ({ ...cur, adultLock: false })); });
    else if (settings.adultPin) { setAdultOpen(false); setSettings((cur) => ({ ...cur, adultLock: true })); }
    else askNewAdultPin((hash) => { setAdultOpen(false); setSettings((cur) => ({ ...cur, adultLock: true, adultPin: hash, adultResetLeft: undefined })); });
  };
  /** Мой профиль › «Сменить PIN 18+»: the old one first. */
  const changeAdultPin = () => askAdultPin(() => askNewAdultPin((hash) => setSettings((cur) => ({ ...cur, adultPin: hash }))));
  /** Forgot the PIN: nothing opens at once (a child could do that too). The lock and its PIN go after 24 hours of the app
   *  being on, counted by a clock the TV's time setting does not move; until then the profile page and every start say so,
   *  and anyone can stop it. */
  const startAdultReset = () => { setAdultForgot(false); setSettings((cur) => ({ ...cur, adultResetLeft: ADULT_RESET_MS })); };
  const cancelAdultReset = () => setSettings((cur) => ({ ...cur, adultResetLeft: undefined }));
  const resetting18 = settings.adultResetLeft !== undefined;
  useEffect(() => {
    if (!resetting18) return;
    let last = performance.now();
    const id = setInterval(() => {
      const now = performance.now(), elapsed = now - last;
      last = now;
      setSettings((cur) => (cur.adultResetLeft === undefined ? cur : { ...cur, adultResetLeft: adultResetLeftAfter(cur.adultResetLeft, elapsed) }));
    }, ADULT_RESET_TICK_MS);
    return () => clearInterval(id);
  }, [resetting18]);
  useEffect(() => {
    if (settings.adultResetLeft === undefined || settings.adultResetLeft > 0) return;
    setAdultOpen(false);
    setSettings((cur) => ({ ...cur, adultLock: false, adultPin: undefined, adultResetLeft: undefined }));
    setFlash({ icon: "check", text: t("adultResetDone") });
  }, [settings.adultResetLeft]);
  // A reset under way is said at every start, so the parent sees it before it is done.
  useEffect(() => {
    const left = settings.adultResetLeft;
    if (left) setFlash({ icon: "warning", text: t("adultResetPending", { hours: Math.max(1, Math.ceil(left / 3_600_000)) }) });
  }, []);
  // A kids profile, or any while the adult lock is closed, sees no adult group or channel anywhere: one filter here, every
  // screen gets the same list. Films and series are not channels: they leave Live TV for their own sections, as on Android.
  const allChannels = useMemo(() => pl.channels.filter((c) => !c.media && !(hideAdult && isAdultFor(c, edits))), [pl.channels, hideAdult, edits]);
  const edited = useMemo(() => applyEdits(allChannels, edits), [allChannels, edits]);
  const channels = edited.shown;
  useEffect(() => prepareStreams(channels, settings.engine), [channels, settings.engine]);
  // Search's index of names (state/nameIndex.ts) and the player's copies of each channel (core/mirrors.ts), made in the
  // background a little after the whole list is in: built at the first press, each was a freeze on a TV.
  useEffect(() => {
    if (!pl.loaded || channels.length === 0) return;
    const id = setTimeout(() => { warmNameIndex(channels); void warmMirrors(channels, () => new Promise((r) => { setTimeout(r, 16); })); }, 4000);
    return () => clearTimeout(id);
  }, [channels, pl.loaded]);
  // Edits follow a channel whose address changed (a new token), by its name (followEdits).
  // Only on the whole list: in a part still coming in, a channel further down would look gone.
  useEffect(() => { if (!pl.loaded) return; setEdits((cur) => { const next = followEdits(cur, pl.channels); if (next !== cur) saveEdits(next); return next; }); }, [pl.channels, pl.loaded]);
  const editsApi = useMemo<EditsApi>(() => ({
    edits, hidden: edited.hidden, all: allChannels,
    edit: (c, patch) => setEdits((cur) => {
      const own = allChannels.find((x) => editKey(x) === editKey(c))?.name ?? c.name;
      const next = patchEdit(cur, editKey(c), { ...patch, was: own });
      saveEdits(next); return next;
    }),
  }), [edits, edited.hidden, allChannels]);
  // The edited guide is made when the guide or the channels change, not with the minute: each minute only the time moves.
  const editedGuide = useMemo(() => editGuide(guide.data, allChannels, edits), [guide.data, allChannels, edits]);
  const pictures = usePictures();
  const guideValue = useMemo(() => ({ data: editedGuide, now: guide.now, logos: settings.logoSource, pictures }), [editedGuide, guide.now, settings.logoSource, pictures]);
  // A provider's catalogue does not come from the channels: the list read again must not download it anew ("Update now" does).
  const vodEntries = pl.active && fromEntries(pl.active.url) ? pl.channels : NO_CHANNELS;
  const vodOwn = useMemo(() => (pl.active ? vodSourceOf(pl.active.url, vodEntries, hideAdult) : null), [pl.active?.url, vodEntries, hideAdult, pl.renewed]);
  // A playlist with no films or series of its own (an M3U of channels, the author's): Films and Series are its cinema
  // channels, split by TMDB (state/cinema.ts). The visible channel list is used, so hidden and adult ones stay out.
  const ownKinds = useMemo(() => (pl.active ? vodKindsOf(pl.active.url, pl.channels) : { movies: false, series: false }), [pl.active?.url, pl.channels]);
  const cinemaOn = !!pl.active && !ownKinds.movies && !ownKinds.series;
  const cinema = useCinema(channels, settings, cinemaOn, section === "movies" || section === "series" || section === "kino");
  // The playlists marked "Films + Series" are there whichever one is open (#5443).
  // A library switched off is nowhere; the only playlist there is, a library too, is in the hall beside being opened as any other.
  const kinoAway = useKinoOff();
  // Whether YouTube opens here is known before the hall is entered.
  useSitesHere();
  useEffect(() => { const id = setTimeout(() => { void lookTube(kinoNews); }, 3_000); return () => clearTimeout(id); }, []);
  // Once a day, on a TV alone, and only while nothing plays and nobody presses anything.
  const watchingNow = useRef(false);
  const overScreen = !!(playing || vodPlay || multiview);
  watchingNow.current = overScreen;
  useEffect(() => (overScreen ? busy("video") : undefined), [overScreen]); // its frames are not the app's
  useEffect(() => whenCalm(tryRutube, () => watchingNow.current || pictureOn()), []);
  const filmShare = useMemo(() => (sheet && pl.channels.length > 0 ? pl.channels.filter((c) => c.media !== undefined).length / pl.channels.length : 0), [sheet, pl.channels]);
  const libraries = useMemo(() => pl.store.list.filter((x) => isLibrary(x) && kinoAway.indexOf(x.id) < 0), [pl.store.list, kinoAway]);
  const films = useFilms(libraries, settings.plEvery, pl.renewed, hideAdult);
  const filmsHere = pl.films.length > 0 ? films.source : null;
  const vod = useMemo(() => joinSources(cinemaOn ? cinema.source : vodOwn, filmsHere), [cinemaOn, cinema.source, vodOwn, filmsHere]);
  const vodSafe = useMemo(() => joinSources(vodOwn, filmsHere), [vodOwn, filmsHere]);
  /** What stands in the film hall beside its own: every library, and what the open playlist has. */
  const activeLibrary = !!pl.active && libraries.some((x) => x.id === pl.active?.id);
  const hallOwn = useMemo(() => (activeLibrary ? films.source : joinSources(cinemaOn ? cinema.source : vodOwn, films.source)), [activeLibrary, films.source, cinemaOn, cinema.source, vodOwn]);
  const sourceOf = (id: string): VodSource => (isKino(id) ? kinoHall : isFilmId(id) && films.source ? films.source : vod as VodSource);
  // The sections with nothing in them leave the side menu; until the list is read they are as in the last run.
  const sport = useMemo(() => hasSport(channels), [channels]);
  const filledOf = pl.active?.url ?? "";
  const known = useMemo(() => savedFilled(filledOf), [filledOf]);
  const listed = !!pl.active && pl.loaded && pl.channels.length > 0;
  const movies = (filmsHere !== null && films.has.movies) || (cinemaOn ? cinema.has.movies : ownKinds.movies), series = (filmsHere !== null && films.has.series) || (cinemaOn ? cinema.has.series : ownKinds.series);
  const filled = useMemo<Filled>(() => (listed ? { movies, series, sport } : known ?? ALL_FILLED), [listed, movies, series, sport, known]);
  useEffect(() => { if (listed) saveFilled(filledOf, filled); }, [listed, filledOf, filled]);
  /** A card of a cinema channel opens the channel itself; any other the film's or the show's page. */
  const openVod = (item: Movie | Show, kind: "movie" | "series", under?: OpenedFilm) => {
    const hit = cinema.channelOf(item);
    // The player gets the whole list, as from the channels screen: its categories are all the playlist's groups (the
    // section's list alone gave only the four or five cinema groups).
    if (hit) open(hit.channel, allListFor(hit.channel, channels)); else setDetails({ item, kind, under });
  };
  const playlistId = pl.active?.id ?? "";
  const [progressTick, setProgressTick] = useState(0);
  // Read once per card opened: it was read and parsed whole again for every episode of a show, at every draw of the list.
  const progressBook = useMemo(() => (details ? loadProgress() : {}), [details, progressTick, playlistId]);
  /** Whose a film or an episode is: its place is kept under that playlist, or under the playlists of films. */
  const placeOf = (id: string): string => (isFilmId(id) ? FILMS : playlistId);
  const progressOf = (kind: "movie" | "series") => (id: string): Progress | undefined => progressBook[progressKey(placeOf(id), kind, id)];
  // With adult things hidden, "Continue watching" keeps only what the sections themselves would show: a film's category
  // must be one of those left. Not known yet (or not to be had): nothing is shown rather than too much.
  const [safeCats, setSafeCats] = useState<{ of: typeof vodSafe; ids: Set<string> } | null>(null);
  useEffect(() => {
    if (!hideAdult || !vodSafe) return;
    let live = true;
    Promise.all([vodSafe.categories("movie"), vodSafe.categories("series")]).then(([m, s]) => {
      if (live) setSafeCats({ of: vodSafe, ids: new Set(m.map((c) => `movie|${c.id}`).concat(s.map((c) => `series|${c.id}`))) });
    }, () => undefined);
    return () => { live = false; };
  }, [vodSafe, hideAdult]);
  const inLibrary = (id: string | undefined) => libraries.some((p) => id !== undefined && id.slice(-p.id.length - 1) === `@${p.id}`);
  const continueRow = useMemo(() => {
    const mine = inLibrary;
    const kept = libraries.length > 0 ? continueWatching(FILMS).filter((r) => mine(r.kind === "movie" ? r.itemId : r.episodeId)) : [];
    const all = kept.length > 0 ? continueWatching(playlistId).concat(kept).sort((a, b) => b.at - a.at).slice(0, 10) : continueWatching(playlistId);
    if (!hideAdult) return all;
    const ids = safeCats && safeCats.of === vodSafe ? safeCats.ids : null;
    return ids ? all.filter((r) => !r.item.category || ids.has(`${r.kind}|${r.item.category}`)) : [];
  }, [playlistId, progressTick, hideAdult, safeCats, vodSafe, libraries]);
  /** The films and shows marked on their page. */
  const [filmMarks, setFilmMarks] = useState<string[]>([]);
  useEffect(() => { setFilmMarks(loadFilmMarks()); }, [book?.activeId]);
  const hallMarks = useMemo(() => new Set(filmMarks), [filmMarks]);
  const hallMarked = useCallback((it: KinoItem) => hallMarks.has(filmMarkOf(placeOf(it.id), "url" in it ? "movie" : "series", it.id)), [hallMarks, playlistId]);
  const hallLists = useMemo(() => (pl.active && !activeLibrary && (movies || series) ? [{ id: HERE, name: pl.active.name }] : []).concat(libraries), [pl.active, activeLibrary, movies, series, libraries]);
  const markWatched = (m: Movie, on: boolean, minutes: number | null) => {
    setWatched(progressKey(placeOf(m.id), "movie", m.id), on, { at: Date.now(), kind: "movie", itemId: m.id, name: m.name, poster: m.poster, item: m }, minutes);
    setProgressTick((n) => n + 1);
  };
  const playMovie = (m: Movie, startMs: number) => {
    setDetails(null);
    setVodPlay({
      key: progressKey(placeOf(m.id), "movie", m.id), title: m.name, url: m.url, headers: m.headers, startMs,
      meta: { kind: "movie", itemId: m.id, name: m.name, poster: m.poster, item: m },
    });
  };
  // A channel's video has the videos beside it in its list: the next one plays by itself, the keys go to both.
  useEffect(() => {
    const it = vodPlay?.meta.item, url = vodPlay?.url;
    if (!it || !url || vodPlay?.trailer || !isClip(it)) return;
    let live = true;
    void clipQueue(it as Movie).then(({ prev, next, as }) => {
      const to = (m: Movie | null) => (m ? { label: m.name, pic: m.poster, play: () => playMovie(m, 0) } : null);
      if (live) setVodPlay((cur) => (cur && cur.url === url ? { ...cur, next: next ? { ...to(next)!, as } : null, prev: to(prev) } : cur));
    }, () => undefined);
    return () => { live = false; };
  }, [vodPlay?.url]);
  const playTrailer = (item: Movie | Show, kind: "movie" | "series", name: string, keys: readonly string[]) => {
    if (keys.length === 0) return;
    setVodPlay({
      key: "", title: name, subtitle: t("filmTrailerPlay"), url: `yt:${keys[0]}`, startMs: 0, trailer: { rest: keys.slice(1) },
      meta: { kind, itemId: item.id, name, poster: item.poster, item },
    });
  };
  const playEpisode = (show: Show, episodes: Episode[], e: Episode, startMs: number) => {
    setDetails(null);
    const n = nextEpisode(episodes, e.id);
    const pv = previousEpisode(episodes, e.id);
    setVodPlay({
      key: progressKey(placeOf(e.id), "series", e.id), title: show.name, subtitle: `${episodeLabel(e)}${e.title ? `  ${e.title}` : ""}`, url: e.url,
      headers: e.headers, startMs, meta: { kind: "series", itemId: show.id, name: show.name, poster: show.poster, item: show, episodeId: e.id, episodeLabel: episodeLabel(e) }, episodes,
      next: n ? { label: `${episodeLabel(n)}${n.title ? `  ${n.title}` : ""}`, play: () => playEpisode(show, episodes, n, 0) } : null,
      prev: pv ? { label: `${episodeLabel(pv)}${pv.title ? `  ${pv.title}` : ""}`, play: () => playEpisode(show, episodes, pv, 0) } : null,
    });
  };
  /** The places reached in the episodes, for the player's own list of them. */
  const episodePlaces = () => { const all = loadProgress(); return (id: string): Progress | undefined => all[progressKey(placeOf(id), "series", id)]; };
  const seen = useHistory(channels, pl.active?.id ?? "", pl.store.list.length, pl.loaded, settings.recentLimit);
  const recents = seen.recents;
  const recentApi = useMemo<RecentApi>(() => {
    const ids = new Set(recents.map((c) => c.id));
    return { has: (c) => ids.has(c.id), remove: seen.remove, clear: seen.clear, count: recents.length };
  }, [recents]);
  // settings functions (Android): the live delay of the playing playlist (Эфир и буфер › per playlist) for the player
  // and the preview. What the player changes goes back into the general settings, never the playlist's own value.
  const liveSettings = useMemo(() => liveSettingsFor(settings, pl.active?.id), [settings, pl.active?.id]);
  const changeFromPlayer = (next: Settings) => setSettings((cur) => (liveSettings === cur || next.buffer !== liveSettings.buffer || next.liveLatency !== liveSettings.liveLatency
    ? next : { ...next, buffer: cur.buffer, liveLatency: cur.liveLatency }));
  // A viewer who leaves in the first moments closes the app by choice: not a start that was cut off.
  // What the TV sends for CH+/−, once each, for the report: some LG sets are said to ignore them (#3325).
  useEffect(() => {
    const seen = new Set<string>();
    const log = (e: KeyboardEvent) => {
      const what = `${e.type} ${e.keyCode} ${e.key}`;
      if (!pagingDirection(e) || seen.has(what)) return;
      seen.add(what);
      journalNote("keys", what);
    };
    window.addEventListener("keydown", log, true);
    window.addEventListener("keyup", log, true);
    return () => { window.removeEventListener("keydown", log, true); window.removeEventListener("keyup", log, true); };
  }, []);

  useEffect(() => {
    const left = () => { if (document.visibilityState === "hidden") startStood(); };
    const gone = () => startStood();
    window.addEventListener("pagehide", gone);
    document.addEventListener("visibilitychange", left);
    return () => { window.removeEventListener("pagehide", gone); document.removeEventListener("visibilitychange", left); };
  }, []);
  // Samsung's home screen: the recently watched channels as tiles, and the channel of the tile that was chosen there. A
  // profile with a PIN shows nothing outside of itself, and adult channels never stand there.
  const homeRow = useMemo(() => (!pl.loaded || !book ? null : !settings.homeRow || isLocked(me) ? [] : recents.filter((c) => !isAdultFor(c, edits))),
    [recents, pl.loaded, !book, settings.homeRow, isLocked(me), edits]);
  const tileNow = useRef<string | null>(null);
  const [tile, setTile] = useState<string | null>(null);
  useHomeRow(homeRow, !!(playing || vodPlay || multiview), t("groupRecent"), (mark) => { tileNow.current = mark; setTile(mark); });
  useEffect(() => {
    if (!tile || !unlocked || book === null || redo || channels.length === 0) return;
    const c = recents.find((x) => tileMark(x) === tile) ?? (pl.loaded ? channels.find((x) => tileMark(x) === tile) : undefined);
    if (!c && !pl.loaded) return; // the playlist still comes in part by part
    tileNow.current = null;
    setTile(null);
    if (!c) { setFlash({ icon: "warning", text: t("sa_settings_startup_channel_unavailable") }); return; }
    startupDone.current = true;
    setVodPlay(null);
    setMultiview(null);
    const list = allListFor(c, channels);
    if (startsOnAll()) startAll.current = list;
    setPlaying({ list, index: list.indexOf(c) });
  }, [tile, unlocked, book, redo, channels, recents, pl.loaded]);
  // settings functions (Android): Запуск приложения, once, when the app first shows unlocked (OwnTVShell.kt): the last
  // channel or the chosen one full screen; a chosen channel that is gone says so and the channels stay.
  const startupDone = useRef(false);
  useEffect(() => {
    if (startupDone.current || tileNow.current || !unlocked || book === null || redo) return;
    const mode = settings.startup;
    if (mode !== "last" && mode !== "channel") { startupDone.current = true; return; }
    if (channels.length === 0) {
      if (pl.status.kind !== "loading" && pl.store.list.length === 0) startupDone.current = true; // nothing to play yet
      return;
    }
    // "Last": the one watched last by its own key. While the playlist is still being read it may not be there yet:
    // wait for it rather than open an older one of the recents.
    const lastOne = mode === "last" ? seen.last() : undefined;
    // A kept copy comes onto the screen part by part with the status already idle: a channel far down the list (a later
    // category) is not there yet in the first parts, and the start took another one. It waits for the whole list.
    if (!lastOne && (pl.status.kind === "loading" || !pl.loaded) && (mode === "last" ? seen.any : true)) return;
    const c = mode === "last" ? lastOne ?? recents[0] : historyResolver(channels)(settings.startupChannel);
    // Favourites and the like are cut from the playlist: from a part of it they would stay short for good.
    if (mode === "last" && c && !pl.loaded && startupList(c, channels, favorites, recents) !== channels) return;
    startupDone.current = true;
    if (playing || vodPlay || multiview) return;
    if (c) {
      if (!mayStartPlaying()) { journalNote("app", "startup channel skipped: the last start was cut off"); return; }
      setTimeout(startStood, START_SAFE_MS);
      const own = mode === "last" ? startupList(c, channels, favorites, recents) : channels;
      // "All channels" as the channels screen shows it, without the hidden categories.
      const list = own === channels ? allListFor(c, channels) : own;
      if (own === channels && startsOnAll()) startAll.current = list;
      else if (mode === "last") resumePlace(c);
      setPlaying({ list, index: list.indexOf(c) });
      return;
    }
    if (mode === "channel") setFlash({ icon: "warning", text: t("sa_settings_startup_channel_unavailable") });
  }, [unlocked, book, redo, channels, pl.status.kind, pl.loaded, tile]);
  // The start plays the last channel as soon as it is in, often while a kept copy of the playlist still comes in part by
  // part: the list it plays from is then a part of the playlist. Once the whole one is there it becomes the list, so
  // the player's channels say "All channels" and CH+/CH- walk every channel (2.8.9).
  const startAll = useRef<readonly Channel[] | null>(null);
  useEffect(() => {
    const was = startAll.current;
    if (!was || was === channels) return;
    // The copy may still come in further parts: followed until the whole playlist is in or another list is picked.
    setPlaying((cur) => {
      if (!cur || cur.list !== was) { startAll.current = null; return cur; }
      const list = allListFor(cur.list[cur.index] ?? null, channels);
      startAll.current = pl.loaded ? null : list;
      const at = list.findIndex((x) => x.id === cur.list[cur.index]?.id);
      return at < 0 ? cur : { ...cur, list, index: at };
    });
  }, [channels]);
  // A channel hidden, renamed or given a logo while one plays: the list CH+/CH- walk follows, the picture stays.
  const listFrom = useRef(channels);
  useEffect(() => {
    if (listFrom.current === channels) return;
    listFrom.current = channels;
    if (!pl.loaded) return;
    setPlaying((cur) => {
      const on = cur?.list[cur.index];
      if (!cur || !on || cur.list === channels) return cur;
      const list = followList(cur.list, channels, on);
      return list === cur.list ? cur : { ...cur, list, index: Math.max(0, list.findIndex((x) => x.id === on.id)) };
    });
  }, [channels]);
  // The TV's own autostart: webOS often keeps the app alive behind the screen and only brings it back on power-on
  // (webOSRelaunch, then visible again), so the start above never runs a second time. Coming back with nothing playing,
  // the startup channel plays again, as on a cold start.
  const relaunchState = useRef({ settings, recents, channels, favorites, unlocked, playing, vodPlay, multiview, book, redo });
  relaunchState.current = { settings, recents, channels, favorites, unlocked, playing, vodPlay, multiview, book, redo };
  useEffect(() => {
    const resume = () => {
      const s = relaunchState.current;
      if (document.hidden || tileNow.current || !s.unlocked || s.book === null || s.redo) return;
      if (s.playing || s.vodPlay || s.multiview || s.channels.length === 0) return;
      const mode = s.settings.startup;
      const c = mode === "last" ? s.recents[0] : mode === "channel" ? historyResolver(s.channels)(s.settings.startupChannel) : undefined;
      if (!c) return;
      const own = mode === "last" ? startupList(c, s.channels, s.favorites, s.recents) : s.channels;
      const list = own === s.channels ? allListFor(c, s.channels) : own;
      setPlaying({ list, index: list.indexOf(c) });
    };
    const onVisible = () => { if (!document.hidden) resume(); };
    document.addEventListener("webOSRelaunch", resume);
    document.addEventListener("visibilitychange", onVisible);
    return () => {
      document.removeEventListener("webOSRelaunch", resume);
      document.removeEventListener("visibilitychange", onVisible);
    };
  }, []);
  // A TV switched off with the remote keeps the app frozen, and on power-on it ran on: the old moment of the channel,
  // the old guide, and an update downloaded meanwhile never started, since the shell installs one only at a start.
  // After a real sleep (the set was off) the app starts over as from cold: the shell runs the newest build, the
  // startup channel plays live. Short sleeps only tune the live channel again (usePlayback). Only on a TV: a browser
  // tab left in the background keeps its page.
  useEffect(() => (detectPlatform() === "browser" ? undefined : watchWake(() => { try { forgetPlace(); window.location.reload(); } catch { /* stays */ } }, TV_OFF_MS)), []);
  // Reminders, as on Android: the guide's "Remind me" sets one; when its moment comes the app asks to switch,
  // switches, or only says so (Settings, Guide). Watch or Close both end it.
  // Kept by this very channel (historyKey): a tvg-id is shared by the SD, HD and +2 copies, and the first of them opened.
  // One set before 2.9.17 is still under the tvg-id.
  const remKey = (c: Channel, start: number): string => (!rem.has(historyKey(c), start) && rem.has(channelKey(c), start) ? channelKey(c) : historyKey(c));
  const reminded = (c: Channel, p: Programme) => rem.has(remKey(c, p.start), p.start);
  const openUpcoming = (c: Channel, p: Programme, list: readonly Channel[]) => setUpcoming({ channel: c, programme: p, list });
  const watchReminder = (r: Reminder) => {
    rem.remove(r);
    const c = findSeen(channels, pl.active?.id ?? "", r.channel, r.of ? [r.of] : undefined); // never the same name in another playlist
    if (!c) { setNote(r); return; } // not in this playlist: said at least
    setVodPlay(null);
    setMultiview(null);
    const list = allListFor(c, channels);
    setPlaying({ list, index: Math.max(0, list.findIndex((x) => x.id === c.id)) });
  };
  useEffect(() => {
    // The playlist first: at a start the channel is not there yet, and the reminder was used up for nothing.
    if (!firstDue || !unlocked || !pl.loaded) return;
    if (settings.reminderMode === "switch") watchReminder(firstDue);
    else if (settings.reminderMode === "notify" && !note) { rem.remove(firstDue); setNote(firstDue); } // one after the other
  }, [firstDue?.channel, firstDue?.start, settings.reminderMode, unlocked, pl.loaded, note === null]);
  useEffect(() => { if (!note) return; const id = setTimeout(() => setNote(null), 8000); return () => clearTimeout(id); }, [note]);

  const watching = playing ? playing.list[playing.index] : null;
  // A channel counts as watched once it has been on for a moment: zapping past it does not fill the history.
  useEffect(() => {
    if (!watching) return;
    const of = pl.active?.id ?? ""; // the playlist open now: another may be picked before the moment has passed
    const id = setTimeout(() => seen.push(watching, of), 2500);
    return () => clearTimeout(id);
  }, [watching?.id, watching?.url]);
  // [lang] changes with the language (and once its table is in): rows that draw again only when their data changes
  // (memoRow) read this context, so they are drawn in the new language at once.
  // The groups' order and hidden ones are kept per playlist; the player's panel and Search read the one shown.
  setCategoriesPlaylist(pl.active?.id ?? null);
  // The archive mark's look is the style sheet's business: the rows are not drawn again for it.
  useEffect(() => {
    document.documentElement.setAttribute("data-days-look", String(settings.daysLook));
    document.documentElement.setAttribute("data-days-color", String(settings.daysColor));
  }, [settings.daysLook, settings.daysColor]);
  const ui = useMemo(() => ({ rowH: settings.rowSize, logos: settings.showLogos, numbers: settings.showNumbers, onLogo: settings.numberOnLogo, program: settings.showProgram, lang: `${settings.language}.${langReady}`, marks }),
    [settings.rowSize, settings.showLogos, settings.showNumbers, settings.numberOnLogo, settings.showProgram, settings.language, langReady, marks]);
  const finishWizard = (r: WizardResult) => {
    setSettings((cur) => ({ ...cur, ...r.settings }));
    if (!book) {
      const b = firstBook(r.guest ? t("guestName") : (r.name ?? ""), r.guest);
      saveBook(b);
      setBook(b);
    }
    if (r.playlist.kind === "url") pl.add(r.playlist.url);
    else if (r.playlist.kind === "file") void pl.addFile(r.playlist.name, r.playlist.text);
    setRedo(false);
  };
  const startBook = (name: string, guest: boolean) => { const b = firstBook(name, guest); saveBook(b); setBook(b); };
  const goToProfile = (id: string, opened: boolean) => {
    if (!book) return;
    saveBook(switchProfile(book, id));
    if (opened) { try { sessionStorage.setItem(UNLOCKED_KEY, id); } catch { /* the PIN is asked once more */ } }
    forgetPlace();
    location.reload(); // another profile = another set of playlists, favourites and guide: start clean
  };
  const switchTo = (id: string) => {
    const target = book?.profiles.find((p) => p.id === id);
    if (!target) return;
    if (!target.pinHash) { goToProfile(id, false); return; } // a lost PIN: its lock screen asks for a new one
    setPinAsk({ title: t("pinEnterFor", { name: target.name }), check: (pin) => verifyPin(pin, target.pinHash), onDone: () => goToProfile(id, true) });
  };
  // The latest book: a new name and kids mode saved together each start from what the other just wrote.
  const bookNow = useRef(book);
  bookNow.current = book;
  const updateBook = (b: ProfileBook) => { bookNow.current = b; saveBook(b); setBook(b); };
  /** The active profile's lock: a new PIN typed twice; removing it, or making it no longer a kids profile, takes the PIN. */
  const askNewPin = (id: string = book?.activeId ?? "", hint?: string) => {
    if (!book) return;
    setPinAsk({ title: t("pinNew"), hint, check: validPin, onDone: (first) => setPinAsk({
      title: t("pinRepeat"), check: (again) => again === first,
      onDone: () => { const b = bookNow.current ?? book; updateBook(setPinHash(b, id, hashPin(first))); setPinAsk(null); },
    }) });
  };
  const withOwnPin = (then: () => void) => {
    const own = book?.profiles.find((p) => p.id === book.activeId);
    if (!own?.pinHash) { then(); return; }
    setPinAsk({ title: t("pinEnterFor", { name: own.name }), check: (pin) => verifyPin(pin, own.pinHash), onDone: () => { setPinAsk(null); then(); } });
  };
  const removePin = () => withOwnPin(() => { const b = bookNow.current; if (b) updateBook(setPinHash(b, b.activeId, null)); });
  const toggleKids = () => {
    const own = book?.profiles.find((p) => p.id === book.activeId);
    if (!book || !own) return;
    const put = (on: boolean) => { const b = bookNow.current ?? book; updateBook(setKids(b, b.activeId, on)); };
    if (!own.kids) put(true);
    else withOwnPin(() => put(false));
  };
  const askDeleteProfile = (id: string) => {
    const target = book?.profiles.find((p) => p.id === id);
    if (!target?.pinHash) { setDeletingProfile(id); return; }
    setPinAsk({ title: t("pinEnterFor", { name: target.name }), check: (pin) => verifyPin(pin, target.pinHash), onDone: () => { setPinAsk(null); setDeletingProfile(id); } });
  };
  const addOne = (name: string) => { if (!book) return; const b = addProfile(book, name); saveBook(b); setBook(b); };
  const doomedProfile = book && deletingProfile ? book.profiles.find((x) => x.id === deletingProfile) : undefined;
  // The control last focused on the page, so Right from the menu (or its icon of the open place) returns exactly there.
  const lastContent = useRef<string | null>(null);
  const backToContent = () => {
    const row = sheetRef.current ? settingsRow(sheetRow.current) : null;
    if (row) { row.focus(); return; } // the menu lay over the settings
    if (section === "live" && liveEntry.current?.enter()) return;
    const all = Array.from(document.querySelectorAll<HTMLElement>(".content [data-focus]"));
    // Never a text field first: it would open the TV's keyboard.
    (all.find((e) => e.dataset.focus === lastContent.current) ?? all.find((e) => !(e instanceof HTMLInputElement)))?.focus();
  };
  // The settings are closed: the screen under them has the focus again, where it was. Their opener gets it first, if it
  // was not the side menu; a window that opens in their place takes its own.
  const sheetWas = useRef(sheet);
  useEffect(() => {
    if (sheetWas.current === sheet) return;
    sheetWas.current = sheet;
    if (sheet) return;
    const id = setTimeout(() => { if (focusLost() && !redo && !document.querySelector("[data-modal]")) backToContent(); }, 0);
    return () => clearTimeout(id);
  }, [sheet]);
  /** The menu's place lit now: Live TV drawn as the guide is still Home. */
  const railSection: Section = section === "guide" && guideAsLive ? "live" : section;
  /** Live TV as the list or as the guide (Вид экрана › Прямой эфир открывается в виде; the toolbar's «Вид телегида»). */
  const showLiveAs = (view: "list" | "guide") => {
    if (settings.liveOpensIn !== view) setSettings((cur) => ({ ...cur, liveOpensIn: view }));
    setGuideAsLive(view === "guide");
    setSection(view === "guide" ? "guide" : "live");
  };
  /** The switch over the channels and the guide: the look is kept and its screen opens at once. */
  const lookAt = (look: Look) => {
    setSettings((cur) => withLook(cur, look));
    setGuideAsLive(look === "grid");
    setSection(look === "grid" ? "guide" : "live");
  };
  // The look chosen in the settings: Live TV stands that way when they are closed.
  const opensIn = useRef(settings.liveOpensIn);
  useEffect(() => {
    if (sheet || opensIn.current === settings.liveOpensIn) return;
    opensIn.current = settings.liveOpensIn;
    if (railSection === "live") showLiveAs(settings.liveOpensIn);
  }, [settings.liveOpensIn, sheet]);
  /** The menu's item of the place open now (or the gear while Settings is up): where focus lands on entering the menu. */
  const nav = navWith(filled, settings.emptySections, settings.vodApart);
  const railTarget = () => (sheetRef.current ? "nav-settings" : `nav-${nav.some(([id]) => id === railSection) ? railSection : "live"}`);
  const focusRail = () => { document.querySelector<HTMLElement>(`.tb-rail [data-focus="${railTarget()}"]`)?.focus(); };
  /** Closes the menu: focus back into the screen (the channels: the open categories, else the current row). */
  const closeMenuToContent = () => { backToContent(); setRailOpen(false, true); };
  /** A press beside the open menu: the menu closes; a focus that never left the screen stays where it is. */
  const pressBeside = () => { if (document.activeElement?.closest(".tb-rail")) closeMenuToContent(); else setRailOpen(false, true); };
  /**
   * OK on a menu item (OwnTVShell.kt selectFromNav, TV-box): another place opens with the focus in it and the menu
   * closes; the place already open closes the menu (on the channels, the categories beside it first).
   */
  const goTo = (id: Section) => {
    fromAir.current = null;
    setDetails(null); // the mouse brings the menu over a film's page too: it stayed over the place chosen
    if (id === railSection && sheet) {
      // The settings close, the screen under them is this very place.
      sheetRef.current = false;
      setSheet(false);
      setTimeout(backToContent, 0);
      return;
    }
    if (id !== railSection) {
      setSheet(false);
      // Home opens Live TV the way it is set to open; the menu's Guide is the plain guide.
      const asGuide = id === "live" && settings.liveOpensIn === "guide";
      setGuideAsLive(asGuide);
      setSection(asGuide ? "guide" : id);
      // The new screen focuses itself as it opens; if it has not after a moment, the focus is put into it.
      let tries = 0;
      const settle = () => {
        if (!document.activeElement?.closest(".tb-rail")) return;
        if (++tries > 20) { backToContent(); return; }
        setTimeout(settle, 50);
      };
      setTimeout(settle, 50);
      return;
    }
    if (id === "live" && liveEntry.current?.closeBeside()) return;
    closeMenuToContent();
  };
  const toggleFavorite = (c: Channel) => setFavorites((f) => toggle(f, favKey(c)));
  // Its channels leave the history and its reminders go with it, as on Android (SourceRepository.deleteSource).
  const removePlaylist = (id: string) => { seen.forget(id, pl.store.list.filter((p) => p.id !== id).length); rem.forget(id); pl.remove(id); };
  const doomed = deleting ? pl.store.list.find((p) => p.id === deleting) : undefined;
  // A programme still to come (the guide, the search, the player's day of a channel): watch its channel or be reminded.
  const programmeDialog = upcoming ? (
      <ProgrammeDialog
        channel={upcoming.channel} programme={upcoming.programme} reminded={reminded(upcoming.channel, upcoming.programme)}
        onWatch={() => { open(upcoming.channel, upcoming.list); setUpcoming(null); }}
        onRemind={() => {
          const { channel: c, programme: p } = upcoming;
          if (canRemind(p.start, Date.now())) rem.add({ channel: historyKey(c), of: playlistOf(c, pl.active?.id ?? ""), channelName: c.name, title: p.title, start: p.start, stop: p.stop, lead: settings.reminderLead });
          setUpcoming(null);
        }}
        onCancelRemind={() => { rem.remove({ channel: remKey(upcoming.channel, upcoming.programme.start), start: upcoming.programme.start }); setUpcoming(null); }}
        onClose={() => setUpcoming(null)}
      />
  ) : null;

  // The lock screen of a profile with a PIN: nothing of it shows before the PIN, another profile can be chosen.
  if (book && !unlocked && me && isLocked(me)) {
    const others = book.profiles.filter((x) => x.id !== me.id);
    const lost = me.pinLost === true;
    return (
      <PinDialog
        key={lost ? `new-${gatePin !== null}` : "pin"}
        title={lost ? t(gatePin === null ? "pinNew" : "pinRepeat") : t("pinEnterFor", { name: me.guest ? t("guestName") : me.name })}
        hint={lost ? t("bkPinGone", { name: me.guest ? t("guestName") : me.name }) : undefined}
        check={(pin) => (!lost ? verifyPin(pin, me.pinHash) : gatePin === null ? validPin(pin) : pin === gatePin)}
        onDone={(pin) => {
          if (lost && gatePin === null) { setGatePin(pin); return; }
          if (lost) { updateBook(setPinHash(book, me.id, hashPin(pin))); setGatePin(null); }
          setUnlocked(true);
        }}
        extra={others.map((o) => (
          <button class="btn" key={o.id} data-focus={`gate-${o.id}`} onClick={() => goToProfile(o.id, false)}>
            {t("pinOtherProfile")}: {o.guest ? t("guestName") : o.name}
          </button>
        ))}
      />
    );
  }

  // The settings (Android: the side menu's gear): over the screens and over the live picture alike, there and gone at once.
  const settingsLayer = sheet ? (
        <Guard area="settings" onFail={(m) => { setSheet(false); setFlash({ icon: "warning", text: m }); }}>
        <SettingsSheet
          page={sheetPage} returnFocus={!sheetFromRail.current} onPage={(pg) => { setSheetFrom("menu"); setSheetPage(pg); }} onClose={() => setSheet(false)} onBack={sheetBack}
          settings={settings} onChange={setSettings} store={pl.store} status={pl.status}
          onAddPlaylist={pl.add} onAddPlaylistFile={pl.addFile} onSelectPlaylist={pl.select} onRefreshPlaylist={pl.refresh} onEditPlaylist={pl.update} onAskDeletePlaylist={setDeleting}
          onAskReset={() => setResetting(true)}
          guide={{ data: guide.data, status: guide.status, outcomes: guide.outcomes, linked: guide.linkedHere, onRefresh: () => void guide.sync(true), onClear: guide.clear }}
          channelCount={pl.channels.length} filmShare={filmShare} active={pl.active} headerGuides={pl.headerGuides}
          book={book ?? firstBook("", true)} onSwitchProfile={switchTo} onAddProfile={addOne}
          onRenameProfile={(name) => { const b = bookNow.current; if (b) updateBook(renameProfile(b, b.activeId, name)); }} onAskDeleteProfile={askDeleteProfile}
          onSetPin={() => withOwnPin(askNewPin)} /* a set PIN is asked for first: a child could put another in its place */ onRemovePin={removePin} onToggleKids={toggleKids} onToggleAdultLock={toggleAdultLock} onChangeAdultPin={changeAdultPin} onCancelAdultReset={cancelAdultReset}
          onQr={(name, address) => setQr({ name, address })}
          update={update} onRedoWizard={() => { setSheet(false); setPlaying(null); setVodPlay(null); setRedo(true); }} channels={channels}
        />
        </Guard>
  ) : null;

  // Over any picture (a channel, a film, the multiview) and over the screens alike: a reminder and the short notes.
  const overPicture = (
    <>
      {prompt ? <ReminderPrompt reminder={prompt} now={Date.now()} onWatch={() => watchReminder(prompt)} onClose={() => rem.remove(prompt)} /> : null}
      {note ? <ReminderNote reminder={note} now={Date.now()} /> : null}
      {flash ? <div class="toast" role="status"><Icon name={flash.icon} size={28} /><span>{flash.text}</span></div> : null}
    </>
  );
  // What Settings asks: its sheet opens over a playing channel too, so its questions must be drawn there as well.
  const asking = !!(pinAsk || adultForgot || doomedProfile || doomed || resetting || qr);
  const questions = (
    <>
      {qr ? <QrDialog name={qr.name} address={qr.address} onClose={() => setQr(null)} /> : null}
      {doomedProfile ? (
        <Confirm
          title={t("profileDeleteTitle")} body={doomedProfile.name} confirm={t("playlistDelete")}
          onCancel={() => setDeletingProfile(null)}
          onConfirm={() => {
            if (book) { purgeProfile(doomedProfile.id); updateBook(removeProfile(book, doomedProfile.id)); }
            setDeletingProfile(null);
          }}
        />
      ) : null}
      {/* A fresh dialog for every question: the digits of "New PIN" must not carry over into "Repeat the PIN". */}
      {pinAsk ? <PinDialog key={pinAsk.title} title={pinAsk.title} hint={pinAsk.hint} check={pinAsk.check} onDone={pinAsk.onDone} onCancel={() => setPinAsk(null)} onForgot={pinAsk.forgot} /> : null}
      {adultForgot ? (
        <Confirm title={t("adultResetTitle")} body={t("adultResetBody")} confirm={t("adultResetStart")}
          onConfirm={startAdultReset} onCancel={() => setAdultForgot(false)} />
      ) : null}
      {resetting ? (
        <Confirm
          title={t("setResetTitle")} body={t("setResetHint")} confirm={t("setResetDo")}
          onCancel={() => setResetting(false)}
          onConfirm={() => { setSettings(DEFAULTS); setResetting(false); }}
        />
      ) : null}
      {doomed ? (
        <Confirm
          title={t("confirmDeleteTitle")} body={doomed.name} confirm={t("playlistDelete")}
          onCancel={() => setDeleting(null)}
          onConfirm={() => { removePlaylist(doomed.id); setDeleting(null); }}
        />
      ) : null}
    </>
  );

  if (multiview) {
    return (
      <UiContext.Provider value={ui}>
        <GuideContext.Provider value={guideValue}><EditsContext.Provider value={editsApi}><RecentContext.Provider value={recentApi}>
        <MultiviewScreen
          initial={multiview.grid} catalog={channels} favorites={favorites} settings={settings}
          maxTiles={clampTiles(settings.multiviewTiles)} maxConnections={multiview.limit}
          suspended={prompt !== null} onFullscreen={(c) => { setMultiview(null); open(c, allListFor(c, channels)); }}
          onExit={() => setMultiview(null)}
        />
        </RecentContext.Provider></EditsContext.Provider></GuideContext.Provider>
        {overPicture}
      </UiContext.Provider>
    );
  }

  // A site whose player nobody can talk to is shown as it is; the others play under the film player's controls.
  const clip = vodPlay ? clipOf(vodPlay.url) : null;
  if (vodPlay && clip && !talkOf(clip)) {
    const over = () => { setVodPlay(null); setProgressTick((n) => n + 1); };
    return (
      <FilmClip key={clip} item={vodPlay.meta.item} kind={vodPlay.meta.kind} settings={settings} keys={[clip]} name={vodPlay.title} still={stillOf(vodPlay.meta.item as KinoItem) ?? null} onClose={over}
        subtitle={vodPlay.subtitle} />
    );
  }

  if (vodPlay) {
    return (
      <UiContext.Provider value={ui}>
      <GuideContext.Provider value={guideValue}><EditsContext.Provider value={editsApi}><RecentContext.Provider value={recentApi}>
        <VodPlayer
          key={vodPlay.url} title={vodPlay.title} subtitle={vodPlay.subtitle} url={vodPlay.url} headers={vodPlay.headers} startMs={vodPlay.startMs}
          settings={settings} next={vodPlay.next} prev={vodPlay.prev}
          // player functions (Android): zoom and audio/subtitle choice are remembered per film or whole series
          trackKey={vodPlay.trailer ? "trailer" : `${playlistId}:${vodPlay.meta.kind}:${vodPlay.meta.itemId}`} trailer={!!vodPlay.trailer}
          onBegun={vodPlay.trailer && vodPlay.trailer.rest.length > 0 ? () => setVodPlay((cur) => (cur?.trailer ? { ...cur, trailer: { rest: [] } } : cur)) : undefined}
          onFailed={vodPlay.trailer && vodPlay.trailer.rest.length > 0 ? () => playTrailer(vodPlay.meta.item, vodPlay.meta.kind, vodPlay.title, vodPlay.trailer!.rest) : undefined}
          onProgress={(positionMs, durationMs) => !vodPlay.trailer && saveProgress(vodPlay.key, { ...vodPlay.meta, positionMs, durationMs, at: Date.now() })}
          onExit={() => { setVodPlay(null); setProgressTick((n) => n + 1); }} suspended={sheet || prompt !== null || asking}
          library={vod ? { source: vod, onOpen: (item, kind) => { setVodPlay(null); setProgressTick((n) => n + 1); openVod(item, kind); } } : undefined}
          item={vodPlay.meta.item} kind={vodPlay.meta.kind} onOpenSettings={() => openSheet(null, "menu")} onSkipParts={(skipParts) => setSettings((cur) => ({ ...cur, skipParts }))}
          favorite={isMarked(filmMarks, placeOf(vodPlay.meta.itemId), vodPlay.meta.kind, vodPlay.meta.itemId)}
          onFavorite={() => setFilmMarks(toggleFilmMark(placeOf(vodPlay.meta.itemId), vodPlay.meta.kind, vodPlay.meta.itemId))}
          series={vodPlay.episodes ? { episodes: vodPlay.episodes, current: vodPlay.meta.episodeId ?? "", places: episodePlaces, play: (e) => {
            const g = episodePlaces()(e.id);
            playEpisode(vodPlay.meta.item as Show, vodPlay.episodes as Episode[], e, g && canResume(g.positionMs, g.durationMs) ? g.positionMs : 0);
          } } : null}
        />
        {settingsLayer}
        {overPicture}
        {questions}
      </RecentContext.Provider></EditsContext.Provider></GuideContext.Provider>
      </UiContext.Provider>
    );
  }

  // The DRM design (Settings › Screen view › Design): the same state drawn by packages/drm, loaded only when chosen.
  if (settings.design === "drm" && book && !redo) {
    if (!drmOn.current) { drmOn.current = true; drmFrom.current = playing?.archive ? moment.current?.() ?? null : null; }
    return (
      <UiContext.Provider value={ui}>
      <GuideContext.Provider value={guideValue}><EditsContext.Provider value={editsApi}><RecentContext.Provider value={recentApi}>
      <DrmGate
        key={`${settings.language}.${langReady}`} channels={channels} favorites={favorites} recents={recents} activeId={pl.active?.id ?? null}
        playlists={pl.lives.length > 1 ? [{ id: ALL_PLAYLISTS, name: t("allPlaylists") }, ...pl.lives] : pl.lives}
        loading={!pl.loaded || pl.status.kind === "loading"} error={pl.status.kind === "error" ? pl.status.message : undefined}
        guide={editedGuide} now={guide.now} settings={liveSettings} playing={playing} playlistId={playlistId} from={drmFrom.current}
        startsLast={() => settings.startup !== "last" && settings.startup !== "channel" && mayStartPlaying()}
        suspended={sheet || prompt !== null || upcoming !== null || asking}
        act={{
          play: open, live: () => setPlaying((cur) => (cur ? { list: cur.list, index: cur.index } : cur)), favorite: toggleFavorite,
          archive: (c, programme, url) => setPlaying((cur) => {
            const list = cur && cur.list.indexOf(c) >= 0 ? cur.list : channels;
            return { list, index: Math.max(0, list.findIndex((x) => x.id === c.id)), archive: { programme, url } };
          }),
          playlist: pl.select, reload: () => { pl.refresh(); }, settings: (page) => openSheet(page === "playlists" ? "playlists" : null, "screen"),
          leave: () => setSettings((cur) => ({ ...cur, design: "skmate" })), exit: () => { exitApp(); }, ready: () => { setTimeout(startStood, START_SAFE_MS); },
          failed: () => { setSettings((cur) => ({ ...cur, design: "skmate" })); setFlash({ icon: "warning", text: t("designFailed") }); },
        }}
      />
      {settingsLayer}
      {programmeDialog}
      {overPicture}
      {questions}
      </RecentContext.Provider></EditsContext.Provider></GuideContext.Provider>
      </UiContext.Provider>
    );
  }
  drmOn.current = false;

  // Not over the picture that this Back led to: the viewer asked for the picture, not for the way out (#6306).
  const exitToast = backAt && !playing ? <div class="toast home-exit-toast" role="status"><span>{t("homePressBackAgain")}</span></div> : null;
  if (playing) {
    const current = playing.list[playing.index] as Channel;
    return (
      <UiContext.Provider value={ui}>
      <GuideContext.Provider value={guideValue}><EditsContext.Provider value={editsApi}><RecentContext.Provider value={recentApi}>
      <Guard area="player" onFail={(m) => { setPlaying(null); setFlash({ icon: "warning", text: m }); }}>
      <PlayerView
        channels={playing.list} catalog={channels} index={playing.index} favorites={favorites} recents={recents}
        onPick={(c, list) => setPlaying({ list, index: Math.max(0, list.findIndex((x) => x.id === c.id)) })}
        onStep={(d) => setPlaying((cur) => (cur ? { list: cur.list, index: (cur.index + d + cur.list.length) % cur.list.length } : cur))}
        onFav={toggleFavorite} onExit={exitPlayer} onRefused={pl.recheck}
        onFresh={(c) => setPlaying((cur) => (cur && cur.list[cur.index]?.id === c.id ? { ...cur, list: cur.list.map((x, i) => (i === cur.index ? c : x)) } : cur))}
        onMultiview={openMultiview} onArchiveOf={openArchive} onUpcoming={openUpcoming}
        archive={playing.archive ?? null} moment={moment} onLive={() => setPlaying((cur) => (cur ? { list: cur.list, index: cur.index } : cur))}
        onArchive={(programme, url) => setPlaying((cur) => (cur ? { list: cur.list, index: cur.index, archive: { programme, url } } : cur))}
        onGo={(to) => { const on = playing.list[playing.index]; if (to === "guide" && on) openGuideAt(on.id); exitPlayer(); setSection(to); fromAir.current = to === "live" ? null : to; }}
        settings={liveSettings} onChangeSettings={changeFromPlayer}
        suspended={prompt !== null || upcoming !== null || asking}
        settingsOpen={sheet} onOpenSettings={() => openSheet(null, "menu")}
        // player functions (Android): the playlist's own "Stop retrying after"
        playlistId={playlistId}
        playlistName={pl.lives.length > 1 ? (markOf(marks, playing.list[playing.index]?.id ?? "")?.name ?? pl.active?.name) : undefined}
      />
      </Guard>
      {exitToast}
      {settingsLayer}
      {programmeDialog}
      {overPicture}
      {questions}
      </RecentContext.Provider></EditsContext.Provider></GuideContext.Provider>
      </UiContext.Provider>
    );
  }

  return (
    <UiContext.Provider value={ui}>
    <GuideContext.Provider value={guideValue}><EditsContext.Provider value={editsApi}><RecentContext.Provider value={recentApi}>
      <main ref={page} class={`content${section === "live" ? " home-on" : ""}${railOpen.current ? " menu-pushed" : ""}${sheet ? " sheet-open" : ""}${details ? " film-on" : ""}`} onFocusIn={(e) => { const id = (e.target as HTMLElement).dataset?.focus; if (id) lastContent.current = id; }}>
        {section === "live" ? (
          <LiveView
            channels={channels} favorites={favorites} status={pl.loaded ? pl.status : { kind: "loading" }} settings={liveSettings} onSettings={changeFromPlayer}
            onOpen={open} onFav={toggleFavorite} left={left} onOpenLeft={openLeft} onForgetLeft={() => setLeft(null)}
            onAddPlaylist={() => openSheet("playlists", "screen")}
            playlists={pl.lives.length > 1 ? [{ id: ALL_PLAYLISTS, name: t("allPlaylists") }, ...pl.lives] : pl.lives} playlistId={pl.active?.id ?? null} onSelectPlaylist={pl.select}
            recents={recents} paused={book === null || redo || (sheet && channelStopsUnder())} /* the wizard covers the screen: no preview stream may hold the TV's only decoder behind it */
            onLook={lookAt} onUpcoming={openUpcoming} onArchive={openArchive} entry={liveEntry}
            adultLocked={settings.adultLock ? adultLocked : null} onAdult={toggleAdult}
          />
        ) : null}
        {/* guide-sport-search: the programme menu sets or cancels a reminder and (un)favours the channel in place (Android GuideProgrammeMenu). */}
        {section === "guide" ? <GuideView onNoGuide={() => { setGuideAsLive(false); setSection("live"); }} onLook={lookAt} settings={settings} channels={channels} favorites={favorites} status={guide.status} onRefresh={() => void guide.sync(true)} onOpen={open} onArchive={openArchive} onUpcoming={openUpcoming} reminded={reminded}
          onFav={toggleFavorite}
          onRemind={(c, p) => { if (reminded(c, p)) rem.remove({ channel: remKey(c, p.start), start: p.start }); else if (canRemind(p.start, Date.now())) rem.add({ channel: historyKey(c), of: playlistOf(c, pl.active?.id ?? ""), channelName: c.name, title: p.title, start: p.start, stop: p.stop, lead: settings.reminderLead }); }} /> : null}
        {section === "sport" ? <SportView channels={channels} favorites={favorites} onOpen={open} onFav={toggleFavorite} /> : null}
        {section === "movies" || section === "series" ? (
          <VodView kind={section === "movies" ? "movie" : "series"} playlist={pl.active?.id ?? ""} source={vod} settings={settings}
            continueRow={continueRow.filter((r) => r.kind === (section === "movies" ? "movie" : "series"))}
            marked={(items) => markedOf(items, filmMarks, placeOf, section === "movies" ? "movie" : "series")} anyMarked={filmMarks.length > 0}
            onOpen={(item) => openVod(item, section === "movies" ? "movie" : "series")}
            onContinue={(r) => setDetails({ item: r.item, kind: r.kind })} />
        ) : null}
        {section === "kino" ? (
          <KinoView own={hallOwn} lists={hallLists} onSources={() => openSheet("playlists", "screen")}
            marked={hallMarked} anyMarked={filmMarks.length > 0}
            continued={begunOnce(continueWatching(FILMS).filter((r) => isKino(r.itemId) && playsHere(r.item)).concat(continueRow).sort((x, y) => y.at - x.at))}
            onOpen={(item, kind) => openVod(item, kind)} onContinue={(r) => setDetails({ item: r.item, kind: r.kind })} />
        ) : null}
        {vod || details ? filmsOpened(details).map((d, i, all) => (
          <VodDetails key={`film${i}`} item={d.item} kind={d.kind} source={sourceOf(d.item.id)} settings={settings} progressOf={progressOf(d.kind)} covered={i < all.length - 1}
            library={{ source: sourceOf(d.item.id), onOpen: (item, kind) => openVod(item, kind, d) }}
            favorite={isMarked(filmMarks, placeOf(d.item.id), d.kind, d.item.id)}
            onFavorite={() => setFilmMarks(toggleFilmMark(placeOf(d.item.id), d.kind, d.item.id))}
            onWatched={(on, minutes) => markWatched(d.item as Movie, on, minutes)}
            onPlayMovie={playMovie} onPlayEpisode={playEpisode} onTrailer={(name, keys) => playTrailer(d.item, d.kind, name, keys)} onClose={() => setDetails(d.under ?? null)} />
        )) : null}
        {/* guide-sport-search: films and series are searched too (Android SearchScreen); OK on one opens its card. */}
        {section === "search" ? <SearchView channels={channels} marks={marks} favorites={favorites} onOpen={open} onArchive={openArchive} onUpcoming={openUpcoming} reminded={reminded} onFav={toggleFavorite}
          settings={settings} vod={vod} onOpenVod={(item, kind) => openVod(item, kind)}
          recents={recents} onGroup={(key) => { rememberLivePlace(key, ""); goTo("live"); }} /> : null}
      </main>
      {/* In season: snowflakes over the whole channels screen, the side menu and the categories too (Settings › Внешний
          вид), under the sheets and popups; the oldest TVs and "animations off" show none. */}
      {section === "live" && settings.festive && festiveSeason() && !OLD_TV && settings.motion !== "off" ? <Festive snow /> : null}
      {/* After the page in the document, so a plain "first control" is never in the menu. The side menu (StageRail.kt, TV-box): out of sight until ◀ brings the focus to it; then an 84-wide strip at the
          left edge, over the screen, which stays where it is. "sk" on top, the places in the middle, the profile at the bottom. */}
      {!compact ? <div ref={railAway} class={`tb-rail-away${railOpen.current ? "" : " off"}`} aria-hidden="true" onMouseDown={(e) => e.preventDefault()} onClick={pressBeside}
        onMouseMove={() => { if (document.querySelector(".home-cats.open") && !document.activeElement?.closest(".tb-rail")) setRailOpen(false, true); /* at once, or a quick press on a category would land here */ }} /> : null}
      <nav
        ref={railBox} class={`tb-rail${railOpen.current ? " open" : ""}`} data-collapsed={railOpen.current || compact ? undefined : ""}
        onFocusIn={(e) => {
          setRailOpen(true);
          // Every entry from the screen lands on the place open now, not on whatever icon lines up (a finger's tap stays on what it hit).
          const from = (e as FocusEvent).relatedTarget as Node | null;
          if ((!from || !(e.currentTarget as HTMLElement).contains(from)) && !(compact && document.documentElement.dataset.input === "touch")) {
            const target = (e.currentTarget as HTMLElement).querySelector<HTMLElement>(`[data-focus="${railTarget()}"]`);
            if (target && target !== e.target) target.focus();
          }
        }}
        onKeyDown={(e) => {
          const k = e.key;
          const code = e.keyCode;
          const up = k === "ArrowUp" || code === 38, down = k === "ArrowDown" || code === 40;
          const left = k === "ArrowLeft" || code === 37, right = k === "ArrowRight" || code === 39;
          // ▶ always leaves for the screen, back to where the viewer was; ◀ goes nowhere. (The bottom bar of a tablet in
          // portrait lies along the foot of the screen: ▲ leaves, ◀ ▶ walk the items.)
          if (bottomBar ? up : right) { e.preventDefault(); e.stopPropagation(); closeMenuToContent(); return; }
          if (bottomBar ? down : left) { e.preventDefault(); e.stopPropagation(); return; }
          // ▲/▼ walk the items in order and stop at the ends (never into the screen beside the menu).
          const dir = bottomBar ? (left ? -1 : right ? 1 : 0) : up ? -1 : down ? 1 : 0;
          if (dir === 0) return;
          e.preventDefault(); e.stopPropagation();
          const all = Array.from((e.currentTarget as HTMLElement).querySelectorAll<HTMLElement>("[data-focus]"));
          const at = all.indexOf(document.activeElement as HTMLElement);
          all[Math.max(0, Math.min(all.length - 1, at + dir))]?.focus();
        }}
        onFocusOut={(e) => { if (!(e.currentTarget as HTMLElement).contains(e.relatedTarget as Node | null)) setRailOpen(false, true); }}
      >
        {compact ? null : <img class="tb-rail-logo" src={skLogo} alt="" onClick={() => goTo("live")} />}
        <div class="tb-rail-mid">
          {nav.map(([id, icon, label]) => (
            <button class={`st-focusable tb-rail-item${railSection === id && !sheet ? " active" : ""}`} key={id} data-focus={`nav-${id}`} aria-label={id === "kino" ? kinoWords().title : t(label)} aria-current={railSection === id && !sheet} onClick={() => goTo(id)}>
              <StageIcon name={icon} size={32} />
              {compact ? <span class="tb-rail-label">{id === "kino" ? kinoWords().nav : t(id === "guide" ? "navGuide" : label)}</span> : null}
            </button>
          ))}
          <button class={`st-focusable tb-rail-item${sheet ? " active" : ""}`} data-focus="nav-settings" aria-label={t("homeNavMore")} aria-current={sheet}
            onClick={() => { if (sheet && !sheetPage) { closeMenuToContent(); return; } if (section === "live" && !sheet) liveEntry.current?.closeBeside(); openSheet(null, "menu"); }}>
            <StageIcon name="gear" size={32} />
            {compact ? <span class="tb-rail-label">{t("homeNavMore")}</span> : null}
          </button>
          {full && !compact ? (
            <button class="st-focusable tb-rail-item" data-focus="nav-full" aria-label={t(full.on ? "fullScreenExit" : "fullScreen")} onClick={full.toggle}>
              <Icon name={full.on ? "fullscreen_exit" : "fullscreen"} size={32} />
            </button>
          ) : null}
          {/* A TV only: the bar of a phone has its places labelled and is full. The same way out as the Settings' last line. */}
          {canExit() && !compact ? (
            <button class="st-focusable tb-rail-item" data-focus="nav-exit" aria-label={t("sa_common_exit")} onClick={() => exitApp()}>
              <SIcon name="POWER" size={32} />
            </button>
          ) : null}
        </div>
        {me && !compact ? (
          <button class={`tb-rail-avatar${me.avatar !== undefined && me.avatar >= 0 ? " pic" : ""}`} data-focus="nav-profile" aria-label={me.guest ? t("guestName") : me.name}
            onClick={() => openSheet("profile", "menu")}
            // OK short switches / opens the profile on the release, OK held (600 ms) opens the avatar picker (StageRail.kt onLongClick).
            onKeyDown={(e) => {
              if (e.key !== "Enter" && e.keyCode !== 13) return;
              e.preventDefault();
              if (e.repeat || avatarHold.current !== null) return;
              avatarHold.current = setTimeout(() => { avatarHold.current = null; setPickingAvatar(true); }, 600);
            }}
            onKeyUp={(e) => {
              if (e.key !== "Enter" && e.keyCode !== 13) return;
              if (avatarHold.current !== null) { clearTimeout(avatarHold.current); avatarHold.current = null; openSheet("profile", "menu"); }
            }}
            onBlur={() => { if (avatarHold.current !== null) { clearTimeout(avatarHold.current); avatarHold.current = null; } }}>
            <Avatar id={me.avatar} initial={((me.guest ? t("guestName") : me.name).trim().slice(0, 1) || "?").toUpperCase()} />
          </button>
        ) : null}
      </nav>
      {/* The clock, the date and the weather (StageStatus.kt): on every screen but Settings; the menu does not move it. */}
      {!sheet ? <HomeStatus look={settings} /> : null}
      {exitToast}
      {settingsLayer}
      <Presence show={picking}>
        {(out) => (
          <PlaylistPicker store={{ list: pl.lives, activeId: pl.store.activeId }} onSelect={pl.select} onClose={() => setPicking(false)} closing={out}
            onManage={() => { setPicking(false); openSheet("playlists", "picker"); }} />
        )}
      </Presence>
      {update.dialog ? (
        <UpdateDialog release={update.dialog} installing={update.state.kind === "installing"} progress={update.state.kind === "installing" ? update.state.progress : undefined} failed={update.failed} onInstall={update.press} onLater={update.later} />
      ) : null}
      <RestoreLeft profiles={book?.profiles ?? []} onPin={(p) => askNewPin(p.id, p.name)} quiet={book !== null && !redo && !sheet && !multiview && !qr && !pinAsk && !update.dialog} />
      <TelegramWelcome quiet={book !== null && !redo && !sheet && !multiview && !qr && !pinAsk && !update.dialog && section === "live"} />
      <Presence show={pickingAvatar && !!me}>
        {(out) => (
          <AvatarPicker selected={me?.avatar} initial={(((me?.guest ? t("guestName") : me?.name) ?? "").trim().slice(0, 1) || "?").toUpperCase()} closing={out}
            onSelect={(id) => {
              if (book && me) updateBook(setAvatar(book, me.id, id));
              setPickingAvatar(false);
              setTimeout(() => document.querySelector<HTMLElement>('.tb-rail [data-focus="nav-profile"]')?.focus(), 0);
            }}
            onClose={() => { setPickingAvatar(false); setTimeout(() => document.querySelector<HTMLElement>('.tb-rail [data-focus="nav-profile"]')?.focus(), 0); }} />
        )}
      </Presence>
      {programmeDialog}
      {overPicture}
      {pl.status.kind === "loading" ? (
        <div class="loading" role="status" aria-label={t("playlistLoading")}>
          <Ticks />
        </div>
      ) : null}
      {questions}
      {book === null || redo ? (
        // Wizard port (Android SetupWizard): it adds the playlist and watches the import itself (`playlists`), shows the
        // guide's state on its last step and can open Settings › TV guide; the new profile gets the kids mark and PIN.
        <Wizard settings={settings} hasProfile={book !== null} onPreview={setSettings}
          playlists={pl} guideLoading={guide.status.kind === "syncing"} guideAttached={pl.headerGuides.length > 0 || settings.epgSources.length > 0}
          onAddGuide={() => openSheet("sources", "menu")} /* Android: Settings › EPG sources (here the "sources" page) */
          onFinish={(r) => { const fresh = book === null; finishWizard(r); const made = fresh ? loadBook() : null; if (made) updateBook(withWizardProfile(made, r)); setTimeout(backToContent, 0); }}
          onCancel={redo ? () => { setRedo(false); setTimeout(backToContent, 0); } : undefined} />
      ) : null}
      {/* The terms of use (Android TermsOfUseScreen), once per TERMS_VERSION, over the wizard; it keeps its own state. */}
      <Terms />
    </RecentContext.Provider></EditsContext.Provider></GuideContext.Provider>
    </UiContext.Provider>
  );
}
