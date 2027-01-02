import { NO_BUFFER_S } from "@skmate/player/src/least";
import { applyMotion, readMsx, setChNavConfig, setStageZoom, TV_WORDS, type MotionSetting } from "@skmate/ui";
import { applyDeviceLook } from "../platform/look";
import { motionRough } from "../platform/smooth";
import { OLD_TV } from "../platform/oldTv";
import { contrast, inkOn, legible } from "./contrast";
import { applyLook, fontStack, setVar, sheetsRewritten } from "./look";
import { recolour } from "./oldColours";

/** "black": the dark look on a full black ground (OLED screens). */
export type ThemeSetting = "system" | "dark" | "light" | "black" | Tone;
/** The colour themes (#5554): the dark look on a coloured ground, its own accent until the viewer picks one. The same on Android and in Lite. */
export type Tone = "midnight" | "violet" | "forest" | "coffee";
export const TONES: ReadonlyArray<{ id: Tone; name: string; accent: string }> = [
  { id: "midnight", name: "Midnight", accent: "#6FB0FF" }, { id: "violet", name: "Violet", accent: "#CBBEFF" },
  { id: "forest", name: "Forest", accent: "#6FDB94" }, { id: "coffee", name: "Coffee", accent: "#FFB95C" },
];
export type EngineSetting = "auto" | "native" | "hls" | "mpegts" | "avplay";
export type AspectSetting = "fit" | "fill" | "cover";
/** Seconds of video the web player keeps buffered: the live delay presets (10 / 30 / 60) or a custom 1–60. */
export type BufferSetting = number;
export type LanguageSetting = "auto" | import("../i18n/languages").LanguageCode;

export type LogoSource = "auto" | "playlist" | "guide";
export interface Settings {
  theme: ThemeSetting;
  motion: MotionSetting;
  language: LanguageSetting;
  engine: EngineSetting;
  aspect: AspectSetting;
  /** Seconds of video hls.js keeps buffered. */
  buffer: BufferSetting;
  /** Seconds an engine may take to show the first frame. */
  openTimeout: 8 | 12 | 20;
  /** Seconds before the player panel hides. */
  osdSeconds: 3 | 5 | 8 | 15 | 30;
  showEngine: boolean;
  autoRestart: boolean;
  /** A live window beside the channel list. */
  preview: boolean;
  /** Without the mini window: OK on a channel opens it full screen at once, not on the second press. */
  openAtOnce: boolean;
  /** ▼ past the last channel goes on to the first, ▲ past the first to the last. */
  listWrap: boolean;
  /** The programme in the channel lists in the large type, the channel's name in the small one (#4890). */
  bigProgram: boolean;
  /** The guide that comes by itself (playlist, provider, shared), as on Android. */
  epgAuto: boolean;
  /** The shared guides that fill channels without a programme (it999): on unless switched off in the EPG catalog. */
  epgShared: boolean;
  /** Hours between downloads of the guide. */
  /** When the guide is downloaded again (2.6.9, Android EpgAutoRefresh): 0 never by itself, -1 at each start, else hours. */
  epgEvery: number;
  /** When the playlist is read again from its link (Android PlaylistAutoRefresh): 0 never, -1 at each start, else hours. */
  plEvery: number;
  /** Guides the user added. */
  epgSources: Array<{ id: string; name: string; url: string }>;
  /** Guides turned off and deleted, by their address (core guideKey), whichever playlist names them (guideChoice.ts). */
  epgOff: string[];
  epgGone: string[];
  /** A proxy for guides the TV cannot reach directly; empty = none. */
  proxy: string;
  /** Height of a row in the channel lists, px. */
  rowSize: 72 | 84 | 96;
  /** Percent of the full-size interface (50–100, step 5, default 100): see clampZoom. */
  uiScale: number;
  showLogos: boolean;
  showNumbers: boolean;
  /** The channel number on the logo's top right corner (true) or in a column left of the logo, as before (false). */
  numberOnLogo: boolean;
  /** A number is the place in the list shown (from one in every group), and the remote's digits pick that place. */
  numberPerGroup: boolean;
  showProgram: boolean;
  /** Categories the viewer likes (from the first-run questions): they go to the top of the list. */
  interests: string[];
  /** Install a new version by itself when nothing is playing; off = ask at every start. */
  autoUpdate: boolean;
  /** When a reminded programme comes: ask to switch, switch, or only say so (as on Android). */
  reminderMode: "ask" | "switch" | "notify";
  /** Minutes before the start a reminder comes: 0, 1 or 5. */
  reminderLead: 0 | 1 | 5;
  /** The Windows app: channels open in VLC or mpv on this computer instead (Android's external player). */
  externalPlayer: "off" | "vlc" | "mpv";
  /** Several live channels on one screen (off by default, as on Android), and the most tiles it may use (1–4). */
  multiview: boolean;
  multiviewTiles: number;
  /** The warning about more than two tiles was accepted once. */
  multiviewWarned: boolean;

  // ---- settings (Android): the rows of the Android settings sheet. Fields marked "stored" keep the choice (and go
  // into a backup) but nothing in the web app acts on them yet.
  /** Rows pinned to "Быстрые настройки", in pin order (Android quickPinnedKeys). */
  quickPinned: string[];
  /** Sound in the live preview (stored). */
  previewAudio: boolean;
  /** The viewer has set the preview's sound themselves: turning the preview on no longer turns the sound on. */
  previewAudioSet: boolean;
  /** Type a channel number on the remote to switch (stored). */
  directTune: boolean;
  /** Prefer SDR when a stream has both (stored: no web API). */
  preferSdr: boolean;
  /** The next episode starts by itself (stored). */
  autoPlayNext: boolean;
  /** Ads and intros in videos (state/skips.ts): both left by themselves, one of them alone, by a button, or played. Set here and in the player. */
  skipParts: "auto" | "ads" | "intros" | "ask" | "off";
  /** Look for a new version 5 s after the app opens; then every 6 h / a day; install any time or 02:00–06:00 (useUpdates). */
  updateOnStart: boolean;
  updateEvery: "start" | "6h" | "day";
  updateWindow: "any" | "night";
  /** Guide time shift, minutes, −720…+840 in steps of 30 (applied in useGuide: every programme moves, archives too). */
  epgOffsetMin: number;
  /** Days of programme kept ahead, 1–14 (applied in useGuide: what a download stores in IndexedDB and the grid reaches). */
  guideDays: number;
  /** Archive time zone (applied in useGuide → core setArchiveZone): automatic = the device's, the device's, or a UTC offset. */
  catchupTz: "auto" | "device" | "manual";
  catchupOffsetMin: number;
  /** Per playlist id: "device" or an offset in minutes; absent = as in Settings (applied, it wins over the global one). */
  catchupPerPlaylist: Record<string, "device" | number>;
  /** Accent preset (applied), or a custom hex. */
  accent: "ink" | "teal" | "blue" | "violet" | "green" | "amber";
  accentHex: string;
  /** Focus highlight: colour ("" = the accent; drawn on the ring styles) and width 0 thin … 3 very thick (Android reads the width nowhere). */
  focusColor: string;
  focusWidth: 0 | 1 | 2 | 3;
  /** Glass and background (stored: the TV-box look draws flat panels, on Android too). */
  bgMode: number;
  bgLook: number;
  bgDim: number;
  bgBlur: number;
  bgGlow: boolean;
  glassOn: boolean;
  glassOpacity: number;
  /** Fonts: family, text size 60–140 and popup text size 50–120 (applied by look.ts). */
  fontFamily: string;
  fontSize: number;
  /** Channel logos in the list rows, percent 70–130 of 100x66 (#976: "make them fit me"). */
  logoSize: number;
  popupFontSize: number;
  /** Popup size, percent 50–120 (the whole popup card scales, look.ts). */
  popupSize: number;
  motionSpeed: "fast" | "normal" | "slow";
  /** Date, time and weather on the home screen (HomeStatus). */
  weatherOn: boolean;
  weatherPlace: string;
  tempUnit: "c" | "f";
  /** Navigation (stored: the TV-box rail does not use it, on Android too); Live TV layout (stored) and how it opens (App). */
  navStyle: "floating" | "docked";
  navSize: number;
  /** Films, Series and Sport stay in the side menu with nothing in them. */
  emptySections: boolean;
  /** Films and Series as two items of the menu beside the film hall. */
  vodApart: boolean;
  navLength: number;
  liveLayout: "stage" | "separate";
  liveOpensIn: "list" | "guide";
  /** The whole look: SkMate, or the light one in the manner of the DRM-play player (src/drm). */
  design: "skmate" | "drm";
  /** Remote buttons (stored). */
  chNav: boolean;
  /** Rows a CH+ / rewind and a CH- / fast-forward page in a list (Android chNavUpSkip / chNavDownSkip, 1..1000, default 10). */
  chNavUp: number;
  chNavDown: number;
  /** Settings › seek step: seconds a film winds per press and on the media keys (Android seekStepSec, default 10). */
  seekStep: number;
  /** Settings › "Left and right rewind live TV": with the controls hidden ◀ ▶ rewind a channel that has a guide and an archive (default off). */
  liveLeftRightRewinds: boolean;
  /** Settings › Шаг перемотки эфира: seconds the first ◀ ▶ press moves in a channel's archive; quick presses and a held
   *  key go faster from there, never slower (Android liveRewindStepSec, LIVE_REWIND_CHOICES, default 30). */
  liveRewindStep: number;
  /** The channel list over the player switches the picture to the channel the cursor rests on (3-2-1); off, only OK does. */
  panelDwell: boolean;
  liveKeys: Record<string, string>;
  /** Back in the channel list goes back into what was being watched (#5536); off, as before 2.9.27: Back twice leaves the app (#5997). */
  backToLive: boolean;
  /** Remember the last category / item, for live, films, series (live applied in LiveView; films and series have no TV-box screen). */
  browseLastCat: boolean[];
  browseLastItem: boolean[];
  /** External player per section; live drives externalPlayer where the Windows app found one. */
  extLive: boolean;
  extMovies: boolean;
  extSeries: boolean;
  /** The recently watched row under the live info (2.6.8); off: the controls at once. */
  playerRecents: boolean;
  /** A picture of the film or series on air on the cards of that row, in place of the logo's plate. */
  recentPictures: boolean;
  /** The recently watched list: the channel the cursor rests on plays in the window, whatever the other lists do. */
  recentPreview: boolean;
  /** Samsung: the recently watched channels as tiles on the TV's home screen (state/homeRow.ts). */
  homeRow: boolean;
  /** How many channels "Recently watched" shows; 0 = all that are kept. */
  recentLimit: number;
  /** The player's channel panel in three columns, the programme beside the list (2.7.1); off: by ▶ only. */
  threeColumns: boolean;
  /** How the channels screen draws its list (Android ChannelViewPrefs): rows, short rows or tiles. */
  channelView: ChannelView;
  /** Which rows, long or short, were there before the tiles: they come back after them (Android KEY_LINES). */
  channelLines: "list" | "compact";
  /** How many channels the list shows at once: 5, 7, 10, 15 or 20; 0 keeps the usual row. */
  channelRows: ChannelRows;
  /** The player's buttons: the order the person chose (empty: the default) and the hidden ones. */
  playerTiles: string[];
  playerTilesOff: string[];
  /** Clock over the video and its look (stored). */
  /** Phone: a light vibration on taps, a firmer one on a long press (packages/ui haptics). */
  haptics: boolean;
  /** The New Year look on the channels screen in season (views/Festive.tsx): snow and lights. */
  festive: boolean;
  playerClock: boolean;
  /** The clock and date in the player's corner with the channel info (TvBoxStreamCorner); off: the logo stays clear. */
  infoClock: boolean;
  /** Where that clock stands: 0 right top (as designed), 1 left top, 2 right bottom, above the info (Android InfoClockPlace): a channel's logo hides under it (#4684). */
  infoClockPlace: number;
  /** The turning circle while a channel opens; off: only when the opening takes long (#4635). */
  zapSpinner: boolean;
  /** Where a channel's logo is taken from first; the other place fills what it lacks, the viewer's own always wins (#4639). */
  logoSource: LogoSource;
  /** The same plate under every logo: a light one hides the white boxes some logos come in (#6161). */
  logoPlate: LogoPlate;
  /** The story of the film on air under the times in the player's info (#3340: some want it gone). */
  infoStory: boolean;
  /** The info plate: the programme on air in the big line, the channel under it (#3405). */
  infoShowFirst: boolean;
  /** The stream's figures (resolution, frames, codec, speed) beside the channel in the info. */
  infoStream: boolean;
  /** The preview window on the channels screen: 0 as it was, 1 large, 2 the largest (#3353). */
  previewSize: number;
  /** The archive mark on a channel: 0 clock and word, 1 word, 2 clock and number, 3 none. */
  daysLook: number;
  /** Its colour: 0 blue, 1 grey, 2 no plate. */
  daysColor: number;
  /** The programme lines in the channel info (title, times, what follows): 0 as designed, 1-3 larger (#2400). */
  infoText: number;
  /** Samsung: the User-Agent sent where the playlist names none ("" = the TV's own); only Samsung's player can send it. */
  userAgent: string;
  clockSize: number;
  clockWeight: number;
  clockBg: number;
  clockColor: number;
  clockAlpha: number;
  /** Which top corner the player clock hangs in: 0 right (as Android), 1 left (web). */
  clockCorner: number;
  /** Default zoom: fit, crop and stretch drive aspect; the other three are stored. */
  zoomMode: "fit" | "crop" | "135" | "stretch" | "original" | "16_9" | "4_3" | "2_39";
  /** Frame rate (stored: no web API). */
  afr: boolean;
  afrPause: number;
  afrResolution: boolean;
  /** Live buffer and delay; drives buffer. */
  liveLatency: "none" | "low" | "balanced" | "stable" | "custom";
  liveCustomSec: number;
  /** Per playlist id: the live delay of that playlist (App liveSettingsFor). */
  latencyPerPlaylist: Record<string, string>;
  /** Stop retrying after, seconds (0 = never) (stored). */
  tuneTimeout: number;
  tuneTimeoutPerPlaylist: Record<string, number>;
  /** Films and archive buffer, seconds (0 = auto) (stored). */
  vodBuffer: number;
  /** Android preferredAudioLang: "app" (the app's own language), "stream" (as it comes) or an ISO 639-2 code. */
  audioLang: string;
  /** Mini player (stored). */
  miniSize: number;
  miniPos: string;
  /** What opens at start (applied in App: the channels, the last channel, Favourites, or the channel picked here). */
  startup: "home" | "last" | "favorites" | "channel";
  /** "Выбранный канал": its channelKey and the name shown in the row. */
  startupChannel: string;
  startupChannelName: string;
  /** Home clock colours (Дата, время и погода): "" = as designed (time Text, date/weather Muted), "accent", or a hex. */
  clockTimeColor: string;
  clockDateColor: string;
  clockWeatherColor: string;
  /** Use the guide proxy above. */
  proxyOn: boolean;
  /** DNS (stored: a web app uses the TV's resolver). */
  dnsOn: boolean;
  dnsServer: string;
  /** Detailed playback log (stored). */
  playbackLog: boolean;
  /** Мой профиль › 18+: adult groups and channels hidden on every profile until the lock's own PIN opens them. Off by default. */
  adultLock: boolean;
  /** The lock's own PIN, set once when it is turned on: `salt:sha256` as the profile PINs (parental.ts hashPin). */
  adultPin?: string;
  /** "Forgot the PIN": app-on time (ms) left until the lock and its PIN go away; until then it is shown and can be stopped.
   *  Not a date: moving the TV's clock must not finish it. */
  adultResetLeft?: number;
  /** screens 2.5.4 (Android programmePosters): a film's TMDB poster in the channel logo's place (Эфир и буфер › Постеры фильмов). */
  programmePosters: boolean;
  /** The poster over the timeline's dot while seeking an archive (views/SeekTimeline); off: the card has no picture. */
  seekPosters: boolean;
  /** The fixed categories of the channel list, each can be hidden: All channels, Recently watched, Catch-up. */
  catAll: boolean;
  catRecent: boolean;
  catArchive: boolean;
  /**
   * player 2.5.4 (Android MetadataConfig, Settings › categories › metadata): TMDB on, the viewer's own key ("" = SkMate's,
   * put in at build time from VITE_SKMATE_TMDB_KEY), and the language TMDB answers in ("" = the app's).
   */
  metadataOn: boolean;
  /** The trailer without sound behind the page of a film, where it plays (state/filmExtras.ts). */
  filmTrailer: boolean;
  /** Rows of the playlist's films by what they are, over its categories. */
  filmPicks: boolean;
  tmdbKey: string;
  tmdbLanguage: string;
}

const KEY = "skmate.settings.v1";
const DAYS_KEY = "skmate.guideDays2932";
/** A TV of 2017 and 2018 (Tizen 3 and 4, webOS 3 and 4: Chromium before 60): a week of guide for a large list is minutes of its one thread. */
export const slowTv = (ua: string = typeof navigator === "undefined" ? "" : navigator.userAgent ?? ""): boolean => /tizen|web0s|webos/i.test(ua) && Number(/Chrome\/(\d+)/.exec(ua)?.[1] ?? 99) < 60;
/** Days of guide such a TV begins with: a weekend without the TV still leaves something to show. Settings › days of guide gives more. */
const SLOW_TV_DAYS = 3, WEEK = 7;
/** The days are the few a slow TV begins with, not the week it had. */
export const fewDays = (days: number): boolean => slowTv() && days === SLOW_TV_DAYS;

export const DEFAULTS: Settings = {
  theme: "system", motion: "auto", language: "auto", engine: "auto", aspect: "fit", buffer: 30,
  openTimeout: 12, osdSeconds: 5, showEngine: true, autoRestart: true, preview: false, openAtOnce: true, listWrap: false, bigProgram: false,
  epgAuto: true, epgShared: true, epgEvery: 12, plEvery: -1, epgSources: [], epgOff: [], epgGone: [], proxy: "",
  rowSize: 84, uiScale: 100, showLogos: true, showNumbers: true, numberOnLogo: true, numberPerGroup: false, showProgram: true, interests: [], autoUpdate: false,
  reminderMode: "ask", reminderLead: 5, externalPlayer: "off", multiview: false, multiviewTiles: 2, multiviewWarned: false,
  quickPinned: ["quick_live_preview", "quick_preview_sound", "quick_channel_numbers", "vp_zoom", "quick_hdr", "quick_autoplay", "quick_check_update"],
  previewAudio: false, previewAudioSet: false, directTune: true, preferSdr: false, autoPlayNext: true, skipParts: "auto", updateOnStart: true, updateEvery: "6h", updateWindow: "any",
  epgOffsetMin: 0, guideDays: !OLD_TV && slowTv() ? SLOW_TV_DAYS : WEEK, catchupTz: "auto", catchupOffsetMin: 0, catchupPerPlaylist: {},
  accent: "ink", accentHex: "", focusColor: "", focusWidth: 1,
  bgMode: 0, bgLook: 0, bgDim: 40, bgBlur: 40, bgGlow: true, glassOn: true, glassOpacity: 50,
  fontFamily: "PLUS_JAKARTA_SANS", fontSize: 100, logoSize: 100, popupFontSize: 100, popupSize: 100, motionSpeed: "normal",
  weatherOn: true, weatherPlace: "", tempUnit: "c", navStyle: "docked", navSize: 0, emptySections: false, vodApart: false, navLength: 0, liveLayout: "stage", liveOpensIn: "list", design: "skmate",
  // Android SettingsRepository: remember_cat_live / remember_last_live on, films and series off.
  chNav: true, chNavUp: 10, chNavDown: 10, seekStep: 10, liveLeftRightRewinds: false, liveRewindStep: 30, panelDwell: false, liveKeys: {}, backToLive: true, browseLastCat: [true, false, false], browseLastItem: [true, false, false],
  extLive: false, extMovies: false, extSeries: false,
  playerRecents: true, recentPictures: true, recentPreview: false, homeRow: true, recentLimit: 0, threeColumns: false, channelView: "list", channelLines: "list", channelRows: 0, playerTiles: [], playerTilesOff: [], haptics: true, festive: false, playerClock: false, infoClock: true, infoClockPlace: 0, zapSpinner: true, logoSource: "auto", infoStory: true, infoShowFirst: false, infoStream: true, previewSize: 0, daysLook: 0, daysColor: 0, infoText: 0, userAgent: "", clockSize: 1, clockWeight: 1, clockBg: 1, clockColor: 0, clockAlpha: 1, clockCorner: 0,
  zoomMode: "fit", afr: false, afrPause: 0, afrResolution: false,
  liveLatency: "balanced", liveCustomSec: 8, latencyPerPlaylist: {}, tuneTimeout: 30, tuneTimeoutPerPlaylist: {}, vodBuffer: 0, audioLang: "app",
  miniSize: 25, miniPos: "br", startup: "home", startupChannel: "", startupChannelName: "",
  clockTimeColor: "", clockDateColor: "", clockWeatherColor: "", proxyOn: true, dnsOn: false, dnsServer: "", playbackLog: false,
  adultLock: false, programmePosters: true, seekPosters: true, catAll: true, catRecent: true, catArchive: true,
  logoPlate: "none",
  // A TV has one decoder for everything: there the trailer is the viewer's own choice.
  metadataOn: true, filmTrailer: typeof navigator === "undefined" || !TV_WORDS.test(navigator.userAgent), filmPicks: true, tmdbKey: "", tmdbLanguage: "",
};

/**
 * The oldest TVs (webOS 1-2, Tizen 2.4) cannot read a guide piece by piece: the whole XMLTV file is held in memory and
 * unpacked there, hundreds of megabytes, and a webOS 2.2 TV restarted itself right after the setup. So the guide's own
 * sources start off there, once; the viewer may turn them on in Settings › TV guide.
 */
export function lightGuide<T extends { epgAuto: boolean; epgShared: boolean }>(s: T): T {
  return { ...s, epgAuto: false, epgShared: false };
}

/**
 * 2.8.9: the guide is read piece by piece since 2.7.8's last build, so an old TV no longer holds the unpacked file whole.
 * Its playlist's own guide comes back on (Vladimir, Tizen 2.4: "the guide does not work"), but one feed only, the
 * lightest the playlist names: "lite" in its address (iptvx.one epg_lite, 9 MB against 40), else the first.
 */
export function lightSources<T extends { url: string }>(list: readonly T[]): T[] {
  if (list.length <= 1) return list.slice();
  const lite = list.find((g) => /lite/i.test(g.url));
  return [lite ?? (list[0] as T)];
}

/**
 * Interface size, 50–100 % in steps of 5. Android goes to 150 % because it lays the screens out anew; here the whole
 * 1728×972 stage is scaled and already fills the TV at 100 %: anything above cuts it off at every edge, and the remote
 * could no longer leave the size row (a report from a TV set to 120 %). A larger size saved before counts as 100 %.
 */
export const ZOOM_MAX = 100;
export function clampZoom(n: number): number {
  return Math.max(50, Math.min(ZOOM_MAX, Math.round(n / 5) * 5));
}

/** The live delay presets as seconds the web player buffers (Android LiveLatency: low, balanced, stable, custom). */
export function bufferFor(latency: Settings["liveLatency"], customSec: number): number {
  return latency === "none" ? NO_BUFFER_S : latency === "low" ? 10 : latency === "stable" ? 60 : latency === "custom" ? Math.max(1, Math.min(60, customSec)) : 30;
}

/** The accent presets' primary colour per theme (PAL:95-124); INK is the theme's own and is not overridden. */
export const ACCENTS: Record<Settings["accent"], { dark: string; light: string }> = {
  ink: { dark: "#F2F0ED", light: "#121212" },
  teal: { dark: "#52DBC8", light: "#006B5E" },
  blue: { dark: "#6FB0FF", light: "#1565C0" },
  violet: { dark: "#CBBEFF", light: "#5B45C9" },
  green: { dark: "#6FDB94", light: "#1B6B3F" },
  amber: { dark: "#FFB95C", light: "#8A5100" },
};

/** The accent drawn now: a custom hex, a preset for the theme, or null for INK (the theme's own). */
export function accentColor(s: Pick<Settings, "accent" | "accentHex"> & { theme?: ThemeSetting }, dark: boolean): string | null {
  if (/^#[0-9a-fA-F]{6}$/.test(s.accentHex)) return s.accentHex.toUpperCase();
  if (s.accent === "ink") return TONES.find((x) => x.id === s.theme)?.accent ?? null;
  return ACCENTS[s.accent][dark ? "dark" : "light"];
}

const COLUMNS_RESET_KEY = "skmate.columns272";
const PREVIEW_RESET_KEY = "skmate.preview273";

/**
 * Opened from Media Station X (its menu links to skmate.uz/?msx=1): no picture starts by itself in the preview there,
 * only a channel the viewer picks plays (MSX has its own player around ours). Remembered for the next starts.
 */
export function inMsx(): boolean {
  return typeof location === "undefined" ? false : readMsx(typeof window === "undefined" ? globalThis as unknown as Window : window);
}

export type UpdateCheck = "never" | Settings["updateEvery"];
/** When a new version is looked for, as the one row says it: the two settings were two rows that said the same (#5977). */
export function updateCheckOf(s: Pick<Settings, "updateOnStart" | "updateEvery">): UpdateCheck {
  return s.updateEvery === "start" && !s.updateOnStart ? "never" : s.updateEvery;
}
export function withUpdateCheck(v: UpdateCheck): Pick<Settings, "updateOnStart" | "updateEvery"> {
  return v === "never" ? { updateOnStart: false, updateEvery: "start" } : { updateOnStart: true, updateEvery: v };
}
/** The quick settings with the row that is gone turned into the one that took its place. */
export function pinsNow(pinned: readonly string[]): string[] {
  const list = pinned.map((k) => (k === "update_startup" ? "update_every" : k));
  return list.filter((k, i) => list.indexOf(k) === i);
}

export type LogoPlate = "none" | "light" | "dark";
export type ChannelView = "list" | "compact" | "tiles";
export type ChannelRows = 0 | 5 | 7 | 10 | 15 | 20;
export const CHANNEL_ROWS: readonly ChannelRows[] = [0, 5, 7, 10, 15, 20];
/** Channels on screen in the short rows and in tiles when no number is chosen; the shortest row; the least height that still shows a programme. */
export const COMPACT_ROWS = 10;
export const TILES_AUTO = 12;
/** Tiles across for [shown] channels on screen: three to five, so a tile keeps room for a name (Android ChannelViewPrefs.columns). */
export const tileColumns = (shown: number): number => (shown <= 6 ? 3 : shown <= 12 ? 4 : 5);

export function load(): Settings {
  // MSX loads this page from the site, so it has no store to update it: the page replaces itself with the newest build (autoUpdate).
  const base = inMsx() ? { ...DEFAULTS, preview: false } : DEFAULTS;
  try {
    const raw = localStorage.getItem(KEY);
    const stored = raw ? (JSON.parse(raw) as Partial<Settings>) : null;
    // Android 2.7.2 turned the three columns off by default. The whole settings object was saved with the old default (on),
    // so a stored "on" cannot be told from a choice: once, it is put back to the new default; the choice made after this holds.
    if (stored && localStorage.getItem(COLUMNS_RESET_KEY) === null) {
      try { localStorage.setItem(COLUMNS_RESET_KEY, "1"); } catch { /* no storage */ }
      stored.threeColumns = DEFAULTS.threeColumns;
      save({ ...DEFAULTS, ...stored });
    }
    // Like the Android app on a weak device (livePreviewDefault = !lowSpecDevice): no picture starts by itself under the cursor; the
    // mini window shows the channel that was opened. Saved "on" cannot be told from the old default, so once it goes off; the viewer may turn it on.
    if (stored && localStorage.getItem(PREVIEW_RESET_KEY) === null) {
      try { localStorage.setItem(PREVIEW_RESET_KEY, "1"); } catch { /* no storage */ }
      stored.preview = false;
      save({ ...DEFAULTS, ...stored });
    }
    // The list over the player switched by itself (3-2-1) by default until 2.7.6: now only OK switches. A saved "on" cannot
    // be told from that old default, so once it goes off; the viewer may turn it on again.
    if (stored && localStorage.getItem("skmate.dwell276") === null) {
      try { localStorage.setItem("skmate.dwell276", "1"); } catch { /* no storage */ }
      if (stored.panelDwell !== false) { stored.panelDwell = false; save({ ...DEFAULTS, ...stored }); }
    }
    // The light build first had motion off by default (2.7.4): once, a saved "off" there goes back to the light motion it
    // now has (fades and slides only); the viewer may turn it off again.
    if (OLD_TV && stored && localStorage.getItem("skmate.oldMotion275") === null) {
      try { localStorage.setItem("skmate.oldMotion275", "1"); } catch { /* no storage */ }
      if (stored.motion === "off") { stored.motion = "auto"; save({ ...DEFAULTS, ...stored }); }
    }
    // 2.8.1: the snow is off by default (it tired the eyes); a saved "on" cannot be told from the old default, so once it
    // goes off; whoever wants it turns it on in Appearance.
    if (stored && localStorage.getItem("skmate.snow281") === null) {
      try { localStorage.setItem("skmate.snow281", "1"); } catch { /* no storage */ }
      if (stored.festive !== false) { stored.festive = false; save({ ...DEFAULTS, ...stored }); }
    }
    // 2.8.0: the screen format (fill, crop, stretch) is one of the quick settings, where the viewer looks first; once, for those who have the
    // list as it was given, it is added after the channel numbers. A list the viewer changed is left alone.
    if (stored && localStorage.getItem("skmate.quickZoom280") === null) {
      try { localStorage.setItem("skmate.quickZoom280", "1"); } catch { /* no storage */ }
      const old = ["quick_live_preview", "quick_preview_sound", "quick_channel_numbers", "quick_hdr", "quick_autoplay", "quick_check_update"];
      const have = stored.quickPinned;
      if (Array.isArray(have) && have.length === old.length && old.every((k, i) => have[i] === k)) { stored.quickPinned = DEFAULTS.quickPinned; save({ ...DEFAULTS, ...stored }); }
    }
    // 2.9.x: the tiles are one of three views; a viewer who had them on keeps them.
    if (stored && (stored as { channelTiles?: boolean }).channelTiles === true && stored.channelView === undefined) stored.channelView = "tiles";
    if (stored && Array.isArray(stored.quickPinned)) stored.quickPinned = pinsNow(stored.quickPinned);
    let got: Settings = stored ? { ...base, ...stored } : base;
    if (OLD_TV && localStorage.getItem("skmate.oldGuide278") === null) {
      try { localStorage.setItem("skmate.oldGuide278", "1"); } catch { /* no storage */ }
      got = lightGuide(got);
      save(got);
    }
    if (OLD_TV && localStorage.getItem("skmate.oldGuide289") === null) {
      try { localStorage.setItem("skmate.oldGuide289", "1"); } catch { /* no storage */ }
      got = { ...got, epgAuto: true };
      save(got);
    }
    // Once, as a saved 7 cannot be told from the usual one: the days chosen after this hold, a week too.
    if (!OLD_TV && stored && slowTv() && localStorage.getItem(DAYS_KEY) === null) {
      try { localStorage.setItem(DAYS_KEY, "1"); } catch { /* no storage */ }
      // Not where the mark did not stay: there it would come at every start and undo the viewer's own week.
      if (localStorage.getItem(DAYS_KEY) !== null && got.guideDays === WEEK && got.epgEvery !== 0) { got = { ...got, guideDays: SLOW_TV_DAYS }; save(got); }
    }
    // MSX: the preview that played by itself goes off once, also where it was saved on; the viewer may turn it on.
    let out = got;
    if (base !== DEFAULTS && localStorage.getItem("skmate.msx.preview") !== "1") {
      localStorage.setItem("skmate.msx.preview", "1");
      out = { ...out, preview: false };
      save(out);
    }
    // From MSX a new build is announced ("an update is out: install"), never installed by itself: a page that reloads on its own while the
    // TV is busy took it down. Once, the automatic install that an earlier build switched on goes off again.
    if (base !== DEFAULTS && localStorage.getItem("skmate.msx.autoupdate274") !== "1") {
      localStorage.setItem("skmate.msx.autoupdate274", "1");
      out = { ...out, autoUpdate: false };
      save(out);
    }
    return out;
  } catch {
    return base; // storage can be unavailable or hold something else: start from the defaults
  }
}

/** The one-time changes of old defaults [load] makes. */
export const ONCE = [COLUMNS_RESET_KEY, PREVIEW_RESET_KEY, "skmate.dwell276", "skmate.oldMotion275", "skmate.snow281", "skmate.quickZoom280", DAYS_KEY];

export function save(s: Settings): void {
  // Settings kept for the first time: there are no old defaults in them, and the second start must not undo what the viewer chose.
  try { if (localStorage.getItem(KEY) === null) for (const k of ONCE) localStorage.setItem(k, "1"); } catch { /* no storage */ }
  // Days other than the kept ones are the viewer's choice: marked, so that it holds in a copy put on another TV as well.
  try { const old = JSON.parse(localStorage.getItem(KEY) ?? "null") as Partial<Settings> | null; if (old && old.guideDays !== undefined && old.guideDays !== s.guideDays) localStorage.setItem(DAYS_KEY, "1"); } catch { /* no storage */ }
  try { localStorage.setItem(KEY, JSON.stringify(s)); } catch { /* the setting just does not persist */ }
}

/** The theme that is actually drawn: "system" follows the TV. */
export function resolveTheme(theme: ThemeSetting, systemDark: boolean): "dark" | "light" {
  return theme === "system" ? (systemDark ? "dark" : "light") : theme === "light" ? "light" : "dark";
}

/**
 * Whether the system asks for the dark look. A TV that does not know the question (webOS 4–6 = Chromium 53–79 before
 * 76, older Tizen) answers neither: then the dark look, the TV's own, never the light one by accident (it painted the
 * category names nearly black on a real LG).
 */
export function systemDark(mm?: (q: string) => { matches: boolean; media: string }): boolean {
  if (!mm) return true;
  const dark = mm("(prefers-color-scheme: dark)");
  const light = mm("(prefers-color-scheme: light)");
  if (dark.media === "not all" || (!dark.matches && !light.matches)) return true;
  return dark.matches;
}

export function applyTheme(theme: ThemeSetting, root: HTMLElement = document.documentElement): void {
  // Asked only where it decides: the question makes the browser style the whole page at once.
  const dark = theme !== "system" || systemDark(typeof matchMedia === "function" ? matchMedia : undefined);
  const next = resolveTheme(theme, dark);
  if (root.getAttribute("data-theme") !== next) root.setAttribute("data-theme", next);
  // The black theme is the dark one (every dark rule holds) with its grounds turned black (tokens.css [data-black]).
  if ((theme === "black") !== root.hasAttribute("data-black")) { if (theme === "black") root.setAttribute("data-black", ""); else root.removeAttribute("data-black"); }
  const tone = TONES.some((x) => x.id === theme) ? theme : null;
  if (root.getAttribute("data-tone") !== tone) { if (tone) root.setAttribute("data-tone", tone); else root.removeAttribute("data-tone"); }
}

export function applyAll(s: Settings, throttled: boolean): void {
  // Each root property is written only when it changes (setVar): a write restyles the whole page, and this runs on
  // every settings change (a toggle in the sheet must not restyle the screen behind it).
  const root = document.documentElement;
  setVar(root, "--row-h", `${s.rowSize}px`);
  setVar(root, "--ui-zoom", String(clampZoom(s.uiScale) / 100));
  setStageZoom(clampZoom(s.uiScale) / 100); // the same on an engine that never reads the variable (Tizen 2.4)
  applyTheme(s.theme);
  // The accent (Внешний вид › Акцентный цвет): the theme's own INK unless a preset or a hex is chosen.
  const accent = accentColor(s, root.getAttribute("data-theme") !== "light");
  setVar(root, "--st-accent", accent);
  // Marks follow the accent (2.7.1, as Android): a coloured one replaces the brand blue; ink, black or white keep it.
  const hue = markHue(accent);
  setVar(root, "--st-blue", hue);
  setVar(root, "--st-blue-rgb", hue ? rgbOf(hue) : null);
  if (hue) root.setAttribute("data-hue", ""); else root.removeAttribute("data-hue");
  applyMotion(s.motion, throttled || motionRough()); // found out on an earlier day: off from the first frame
  applyDeviceLook(root);
  // Remote buttons: the list paging keys (CH+/CH-, rewind/forward) follow Settings › Remote buttons in every list.
  setChNavConfig({ enabled: s.chNav, up: s.chNavUp, down: s.chNavDown });
  // An engine without CSS variables reads none of them: the theme's colours go into the stylesheet itself. The focus plate is the usual one there.
  if (OLD_TV) {
    const onUsual = legible(hue ?? BLUE, PLATE);
    if (recolour(root, { "--st-accent": accent, "--st-blue": hue, "--st-blue-rgb": hue ? rgbOf(hue) : null, "--st-on-blue": hue ? inkOn(hue) : null,
      "--st-edge": edgeOf(hue, root.getAttribute("data-theme") !== "light"), "--st-plate-blue": hue ? onUsual : null, "--st-on-plate-blue": hue ? inkOn(onUsual) : null })) sheetsRewritten();
  }
  // settings functions (Android): fonts, popup size, animation speed, focus highlight colour (state/look.ts).
  applyLook(s);
  if (s.logoPlate === "light" || s.logoPlate === "dark") root.setAttribute("data-logo-plate", s.logoPlate); else root.removeAttribute("data-logo-plate");
  if (s.bigProgram) root.setAttribute("data-big-prog", ""); else root.removeAttribute("data-big-prog");
  setVar(root, "--st-font", fontStack(s.fontFamily));
  // Settings › logo size: the list rows' channel logos (channels screen and player panel), one value for both.
  const k = Math.max(70, Math.min(130, s.logoSize || 100)) / 100;
  setVar(root, "--st-row-logo-w", `${Math.round(100 * k)}px`);
  setVar(root, "--st-row-logo-h", `${Math.round(66 * k)}px`);
  // The focus plates take the chosen colour too (#webos: "the highlight stays white whatever colour is picked").
  setVar(root, "--st-focus-plate", /^#[0-9a-fA-F]{6}$/.test(s.focusColor) ? s.focusColor : null);
  // On a dark chosen colour the text on the plate turns white (ui.css [data-plate="dark"]): whichever reads better.
  if (!OLD_TV && /^#[0-9a-fA-F]{6}$/.test(s.focusColor) && plateWantsLightText(s.focusColor)) root.setAttribute("data-plate", "dark");
  else root.removeAttribute("data-plate");
  setVar(root, "--st-edge", edgeOf(hue, root.getAttribute("data-theme") !== "light"));
  setVar(root, "--st-edge-w", EDGE_WIDTHS[s.focusWidth] ?? null);
  // What is drawn in the marks' colour, and the quiet words, on the focused row and on plates of that colour.
  const plate = /^#[0-9a-fA-F]{6}$/.test(s.focusColor) ? s.focusColor : PLATE, onPlate = legible(hue ?? BLUE, plate);
  setVar(root, "--st-on-blue", hue ? inkOn(hue) : null);
  setVar(root, "--st-plate-blue", onPlate);
  setVar(root, "--st-on-plate-blue", inkOn(onPlate));
  setVar(root, "--st-plate-muted", legible("#474645", plate));
  setVar(root, "--st-plate-dim", legible("#5C5C5B", plate));
}

/** The frame of the chosen item by the width picked in the settings; null is the usual one (tokens.css). */
const EDGE_WIDTHS = ["2px", null, "5px", "7px"];
/** Of all the grounds a chosen item may lie on, the one hardest to be told from: the lightest plate of the dark themes, the darkest of the light one. */
export const EDGE_GROUND = { dark: "#3A3A3C", light: "#E0E2E4" };
/** The colour of that frame: the accent, 3 to 1 on every ground; null (the theme's own ink) without a coloured one. */
export const edgeOf = (hue: string | null, dark: boolean): string | null => (hue ? legible(hue, dark ? EDGE_GROUND.dark : EDGE_GROUND.light, 3) : null);

/** SkMate's blue, and the darkest of the focus plates drawn while no colour is chosen (white in the lists, a light grey elsewhere). */
const BLUE = "#0086FC", PLATE = "#E0E2E4";

/** Whether white text reads better than the near-black one (#121212) on a plate of [hex]. */
export function plateWantsLightText(hex: string): boolean {
  return contrast("#FFFFFF", hex) > contrast("#121212", hex);
}

/**
 * The settings a channel of [playlistId] plays with: its own live delay (Эфир и буфер › per playlist) when it has
 * one, else the general one (Android: the source's livePreroll override).
 */
export function liveSettingsFor(s: Settings, playlistId: string | null | undefined): Settings {
  const own = playlistId ? s.latencyPerPlaylist[playlistId] : undefined;
  if (!own) return s;
  const latency = own as Settings["liveLatency"];
  const buffer = bufferFor(latency, s.liveCustomSec);
  return buffer === s.buffer && latency === s.liveLatency ? s : { ...s, liveLatency: latency, buffer };
}

/** The marks' colour for an accent: itself when it has colour, null (the brand blue) for grey, black or white. */
export function markHue(accent: string | null): string | null {
  if (!accent || !/^#[0-9a-fA-F]{6}$/.test(accent)) return null;
  const [r, g, b] = rgbOf(accent).split(", ").map(Number) as [number, number, number];
  const max = Math.max(r, g, b), min = Math.min(r, g, b);
  return max - min < 40 ? null : accent;
}

function rgbOf(hex: string): string {
  const n = parseInt(hex.slice(1), 16);
  return `${(n >> 16) & 255}, ${(n >> 8) & 255}, ${n & 255}`;
}
