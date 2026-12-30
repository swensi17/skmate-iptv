import { knowSegment, liveLagKnown, measureLiveLag } from "../state/liveLag";
import { note } from "../state/journal";
import { freshAddress } from "../state/followList";
import { approachStep, behindAt, freshTick, openedAt, pieceAfter, REACH_MARGIN_S, archiveSeekTarget, archiveStepSec, fracIn, heldZapDue, HOLD_GAP_MS, holdStepSec, liveRewindStepOf, leftProgramme, programmeMarks, QUICK_PRESS_MS, seekWindow as seekSpan } from "./archiveSeek";
import { keepArchivePlace, INSIDE_WAIT_MS, insidePiece, sameAddress, SCRUB_FROM } from "../state/archiveResume";
import { leftArchive, programmeAt, recordedAt, scrubUrl } from "../state/leftArchive";
import { SeekTimeline } from "./SeekTimeline";
import { FiniteWatch } from "../state/finite";
import { Marquee } from "./ChannelRow";
import { TransportIcon } from "./TransportIcon";
import { isFavorite } from "../state/favorites";
import { useContext, useEffect, useLayoutEffect, useMemo, useRef, useState } from "preact/hooks";
import {
  behindLive, earlierArchiveUrls, flussonicCopies, flussonicRecordingUrl, lagBehind, LIVE_EDGE_S, pickMirrors, timeshiftPhpAlternate,
  type Channel, type LiveAnchor, type SeekWindow,
} from "@skmate/core";
import type { Programme } from "@skmate/epg";
import { useLogoTint } from "./logoTint";
import { fetchRenditions, LG_SUBTITLE_BASE, itemPrefs, pictureMoved, showAudioTile, type TrackOption, showSubtitleTile, streamWarmer, WARM_NEXT_MS, type ZoomMode } from "@skmate/player";
import { focusFirst, haptic, Icon, isBack, Presence, type IconName } from "@skmate/ui";
import { t } from "../i18n";
import { canExit, detectPlatform, exitApp, remoteKey, type RemoteKey } from "../platform";
import { backLeaves, listBackLeaves, LIVE_JOB_TILES, liveJobRepeats, liveKeyFree, liveKeyIsCustom, liveKeyJob, type LiveJob, type LiveKeyName } from "./liveKeys";

const onTizen = typeof navigator !== "undefined" && detectPlatform() === "tizen";
/** A TV whose own player opens recordings: Samsung or LG. */
const onTv = onTizen || (typeof navigator !== "undefined" && detectPlatform() === "webos");
import { channelKey } from "../state/favorites";
import { channelZoom, keepChannelZoom } from "../state/channelZoom";
import { historyKey } from "../state/history";
import { PictureMouse, useWatchedInBar } from "../state/windowBar";
import { desktop, desktopWith, startRecording, stopRecording, useFullScreen, useRecording } from "../state/desktop";
import { GuideContext } from "../state/GuideContext";
import { logoOf } from "./logoPick";
import type { Settings } from "../state/settings";
import { UiContext } from "../state/UiContext";
import { warmNext, warmOnly } from "../state/warmNext";
import { pageInWindow, usePlayback } from "../state/usePlayback";
import { playerFor, rememberPlayer, useSoundAsk } from "../state/soundPlayer";
import { useLongLoading } from "../state/useLongLoading";
import { clock } from "../time";
import { InfoChannelMark } from "./InfoChannelMark";
import { ChannelLogo } from "./ChannelLogo";
import {
  AspectDialog, clockSec, compactLayout, CornerClock, infoClockPlace, hms, Loading, PauseMark, PlayerError, RecBadge, resolutionChip, signed, SleepDialog,
  TrackDialog, TrackGlyph, useTick, useZoomStyle,
} from "./PlayerChrome";
import { PlayerPanel, type DockRect, type Go, type PanelTab } from "./PlayerPanel";
import { aboutText, ProgrammePoster } from "./ProgrammeArt";
import { engineLabel, LiveFacts, StreamCorner, useStreamFacts } from "./StreamCorner";
import { useProgrammeArt, useProgrammeStill, type ArtSettings } from "../state/tmdb";
import { arrangeTiles, leadTiles, canPip as canPipHere } from "../state/playerTiles";
import { canTake, dress } from "../state/handOver";
import { isVolumeKey } from "../platform/volumeKeys";
import "./player.css";

export type { Go, PanelTab };

interface Props {
  channels: readonly Channel[];
  /** The whole playlist: copies of a channel are looked up here, not only in the list being browsed. */
  catalog: readonly Channel[];
  /** The playing channel has another address in the playlist now: it goes on from there. */
  onFresh?: (c: Channel) => void;
  /** The channel was refused: the playlist may be out of date. */
  onRefused?: () => void;
  index: number;
  favorites: ReadonlySet<string>;
  /** Recently watched channels, the latest first. */
  recents: readonly Channel[];
  /** A channel picked in a side list: it plays, and [list] is what the channel keys step through. */
  onPick: (c: Channel, list: readonly Channel[]) => void;
  /** A step through the list, +1 or -1: applied to the latest position, so a held key never works from a stale one. */
  onStep: (delta: number) => void;
  onFav: (c: Channel) => void;
  onExit: () => void;
  settings: Settings;
  onChangeSettings: (s: Settings) => void;
  /** Leave the player for another place of the app (the side menu's Sport, Guide, Search). */
  onGo: (to: Go) => void;
  /** A past programme played from the provider's recording; null for the live stream. */
  archive: { programme: Programme; url: string } | null;
  /** Set by the player: the recorded moment on screen (wall clock), null for the live picture. */
  moment?: { current: (() => number | null) | null };
  /** Back from the recording to the channel live. */
  onLive: () => void;
  /** Play [programme] from the provider's archive at [url] (the timeline's rewind into the archive). */
  onArchive: (programme: Programme, url: string) => void;
  /** Open the multiview with [channel] as its first tile (the setting is on, a channel is live). */
  onMultiview: (channel: Channel) => void;
  /** Kept for the App's wiring; the TV-box panel's day only shows (Android), so these are not called. */
  onArchiveOf?: (channel: Channel, programme: Programme, list: readonly Channel[]) => void;
  onUpcoming?: (channel: Channel, programme: Programme, list: readonly Channel[]) => void;
  /** A dialog of the app is over the picture (a reminder, a programme to come): the remote is its, not the player's. */
  suspended?: boolean;
  /** The playlist the channels come from: its own "Stop retrying after" applies when it has one. */
  playlistId?: string;
  /** The app's own Settings sheet is open over the picture (Android: the side menu's gear opens Settings over the live picture). */
  settingsOpen?: boolean;
  onOpenSettings?: () => void;
  /** With more than one playlist: the name of the one this channel comes from, in the info (#700). */
  playlistName?: string;
}

/** What the player can wind through now: the seekable range, else what is buffered; null before any picture. */
function seekWindow(el: HTMLVideoElement): SeekWindow | null {
  const r = el.seekable.length > 0 ? el.seekable : el.buffered;
  if (r.length === 0) return null;
  const start = r.start(0);
  const end = r.end(r.length - 1);
  return Number.isFinite(end) && end > start ? { start, end } : null;
}

/** The live window a stream reports (hls.js does, the TV's own decoder may not); null when none. */
function liveWindow(el: HTMLVideoElement): SeekWindow | null {
  if (el.seekable.length === 0) return null;
  const start = el.seekable.start(0);
  const end = el.seekable.end(el.seekable.length - 1);
  return Number.isFinite(end) && end - start > LIVE_EDGE_S ? { start, end } : null;
}

/** PlayerHud.kt: the info hides 4.5 s after the last key (here the "OSD" setting), 8 s on the timeline or the tiles. */
const BUSY_HIDE_MS = 8_000;
/** The seek counter stays 1.5 s after the last press; a press later starts a new run. */
const SEEK_RUN_SHOW_MS = 1_500;
/** A new archive address is opened once the run of presses rests (a TV re-opens a stream per address). */
const SCRUB_APPLY_MS = 1_500;
/** A film is not opened again for it, only wound: it goes sooner. */
const FILM_APPLY_MS = 600;
/** The clock of the controls: each second on the timeline, else as often as its bar moves by a pixel or so. */
const SEEK_TICK_MS = 1_000;
const INFO_TICK_MS = 5_000;
/** A held key repeats every 30-100 ms: the player is drawn again at most this often meanwhile, so a slow TV keeps up. */
const RUN_PAINT_MS = 70;
const DIRECT_TUNE_TIMEOUT_MS = 2_000;
const DIRECT_TUNE_FEEDBACK_MS = 1_500;
const MAX_DIRECT_TUNE_DIGITS = 5;
/** The share of the screen's width at each side where a pointer click opens the channel lists (POINTER_EDGE). */
const POINTER_EDGE = 0.22;
/** A stall longer than this gets the "reconnecting" line under the spinner. */
const RECONNECT_NOTICE_MS = 10_000;



/** The wall-clock moment each archive address opened by the timeline starts at (the address itself does not say). */

/** An address's form without anything of it that is the viewer's: the file's kind and the names of its parameters. */
function addressForm(url: string): string {
  try {
    const u = new URL(url);
    const file = u.pathname.split("/").pop() ?? "";
    const cut = /^(timeshift_abs|timeshift_rel|archive|index|video|mono)-\d/i.exec(file)?.[1];
    const kind = cut ? `${cut.toLowerCase()}-… ${/\.(\w+)$/.exec(file)?.[1] ?? ""}` : /\.m3u8?$/i.test(file) ? "m3u8" : /\.ts$/i.test(file) ? "ts" : /(^|[-_])(timeshift|archive)/i.test(u.pathname) ? "archive path" : "no extension";
    const names = Array.from(new Set(Array.from(u.searchParams.keys()))).slice(0, 6).join(",");
    return `${kind}${names ? ` ?${names}` : ""}`;
  } catch { return "not an address"; }
}

type Step = "info" | "seek" | "tiles";
/** The key last pressed in the row under the timeline: opening the archive or going live must not move the cursor off it. */
let keptKey: { id: string; at: number; of: string } | null = null;
const keepKey = (channelId: string): string | null => keptKey && keptKey.of === channelId && Date.now() - keptKey.at < 6000 ? keptKey.id : null;
interface RowCard { id: string; label: string; run: () => void; icon?: IconName; channel?: Channel }
const RECENT_MAX = 10;
/** Into a programme by more than this, |◀ goes back to its start; within it, to the programme before. */
const PROGRAMME_START_GRACE_S = 10;
interface TileDef { id: string; icon: IconName; label: string; run: () => void; active?: boolean; glyph?: "audio" | "subtitle" }

/**
 * Full-screen playback, as the Android TV app's TV-box player (PlayerHud.kt, docs/android-design-spec.md §2d.8):
 * - Hidden: OK shows the info; ▲ ▼ change channel (and show it); ◀ the channel panel, ▶ the recently watched; in the
 *   archive ◀ ▶ move through it. Back leaves the player. CH± zap from anywhere, the digits tune a channel by number.
 * - Info: OK pauses and plays; ▼ the timeline (where ◀ ▶ rewind, a channel with an archive or a live window and a
 *   guide), ▼ again the tiles; ▲ and Back step back up.
 * - A programme opened from the guide's archive gets the classic HUD instead (top bar, transport, seek bar).
 */
export function PlayerView(p: Props) {
  const { channels, catalog, index, settings, archive, suspended = false } = p;
  const channel = channels[index] as Channel;
  const video = useRef<HTMLVideoElement>(null);
  const full = useFullScreen();
  const ui = useContext(UiContext);
  const guide = useContext(GuideContext);
  // A recording plays from its own address; its only fallback is the PHP form some Xtream panels need instead.
  // A TV gets a finished Flussonic programme as a closed recording (see flussonicRecordingUrl), the usual address next. LG
  // too: its player takes the growing playlist for a live stream just the same (#4500, webOS 6).
  const closedRec = useMemo(() => (onTv && archive ? flussonicRecordingUrl(archive.url, channel.url, archive.programme.stop + (channel.catchupCorrectionMin ?? 0) * 60_000) : null), [channel, archive?.url]);
  const target = useMemo(() => (archive ? { ...channel, url: closedRec ?? archive.url } : channel), [channel, archive?.url, closedRec]);
  const mirrors = useMemo(() => {
    if (!archive) return pickMirrors(channel, catalog);
    const alt = timeshiftPhpAlternate(archive.url);
    // Near the live edge a TV clock running ahead asks for an archive that has not begun yet (404): a little earlier then.
    const earlier = earlierArchiveUrls(archive.url).map((url) => ({ ...channel, url }));
    const usual = closedRec ? [{ ...channel, url: archive.url }] : [];
    const more = flussonicCopies(archive.url, channel.url, archive.programme.stop + (channel.catchupCorrectionMin ?? 0) * 60_000, onTv).map((url) => ({ ...channel, url }));
    return [...usual, ...more, ...(alt ? [{ ...channel, url: alt }] : []), ...earlier];
  }, [channel.id, catalog, archive?.url, closedRec]);
  // Timeshift: the live stream opened this far behind its edge, on hls.js (the TV's own decoder cannot); 0 = live.
  const [liveBehind, setLiveBehind] = useState(0);
  useEffect(() => { setLiveBehind(0); }, [channel.id, archive?.url]);
  // Android "Stop retrying after": the playlist's own value, else the setting (0 = never); live only (LiveTuneController).
  const tuneSecs = (p.playlistId ? settings.tuneTimeoutPerPlaylist[p.playlistId] : undefined) ?? settings.tuneTimeout;
  const itemKey = channelKey(channel);
  // #772: a channel whose own-decoder stream has audio tracks the TV does not tell is reopened on hls.js for a track,
  // and opens there at once the next time (#935); the same for subtitles, and on Samsung for its own player.
  const [engineOverride, setEngineOverride] = useState(() => playerFor(itemKey, !archive));
  const [renditions, setRenditions] = useState<TrackOption[]>([]);
  /** Subtitles the TV's decoder does not tell of, and the one asked for (null = off) while hls.js opens to switch them. */
  const [subRenditions, setSubRenditions] = useState<TrackOption[]>([]);
  const [pendingSub, setPendingSub] = useState<{ track: TrackOption | null } | null>(null);
  useEffect(() => { setEngineOverride(playerFor(itemKey, !archive)); setRenditions([]); setPendingSub(null); setSubRenditions([]); }, [channel.id, archive?.url]);
  const [panel, setPanel] = useState<PanelTab | null>(null);
  /** Where the picture stands beside the channel list; null: over the whole screen. */
  const [docked, setDock] = useState<DockRect | null>(null);
  // The panel fades away over the picture already full: left in its corner till then, it stood small on black (#5696).
  const dock = panel !== null ? docked : null;
  const own = useRef<HTMLVideoElement | null>(null);
  useLayoutEffect(() => { own.current = video.current; }, []); // before usePlayback puts the one that came over in its place
  /** The channel already plays in the list's window: its picture goes on here. */
  const passes = !archive && liveBehind === 0
    && !(engineOverride === "avplay" && pageInWindow({ small: true, engine: engineOverride, userAgent: settings.userAgent }, target.headers));
  // One that plays on hls.js for its track does not go on with the window's player: that one has no such track.
  const takes = passes && engineOverride !== "hls";
  const [came] = useState(() => takes && canTake(target.url));
  /** A recording opened again that cannot be wound to where it was: the archive from that moment. */
  const lostRef = useRef<(s: number) => void>(() => undefined);
  const { state, engine, paused, retry, togglePause, tracks, selectAudio, selectSubtitle, reason, opening, facts: engineFacts } = usePlayback(video, target, {
    userAgent: settings.userAgent, engine: engineOverride ?? settings.engine, openTimeoutMs: settings.openTimeout * 1000, autoRestart: settings.autoRestart,
    // A recording is played like a film: Settings › films and archive buffer (0 = Auto, hls.js' own); live keeps the live delay.
    bufferSeconds: archive ? settings.vodBuffer : settings.buffer,
    liveBehindSeconds: liveBehind,
    tuneBudgetMs: archive ? 0 : Math.max(0, tuneSecs) * 1000,
    log: settings.playbackLog,
    trackKey: itemKey,
    explain: true,
    live: !archive,
    small: panel !== null, // not [dock]: that one goes only after the list has slid away, and a picked channel opened twice
    // Left for the channel list, the picture goes on in the window there.
    gives: passes,
    // Opened from there, it comes from the window.
    takes,
    // A recording that cannot be wound (a raw stream): its address from that moment.
    onLostPlace: (s) => lostRef.current(s),
  }, mirrors);
  // The channel does not open and the playlist has another address for it by now: that one is opened. A refusal (an old
  // token) asks the link for the playlist again; the new list then brings the address here.
  useEffect(() => {
    if (state !== "failed" || archive) return;
    const now = freshAddress(channel, catalog);
    if (now) { note("player", `${channel.url} failed: the playlist's new address`); p.onFresh?.(now); return; }
    if (reason === "http400" || reason === "http401" || reason === "http403" || reason === "http404") p.onRefused?.();
  }, [state === "failed", reason, catalog]);
  // How a recording opened goes into the report: "the archive does not work" said nothing of what the player was given.
  useEffect(() => {
    if (!archive || (state !== "playing" && state !== "failed")) return;
    if (state === "playing" && !engine) return;
    const el = video.current;
    note("archive", `${state === "failed" ? "not opened" : `opened on ${engine}`}, ${addressForm(opening.url)}, length ${el && Number.isFinite(el.duration) ? `${Math.round(el.duration)}s` : "open"}, catchup ${channel.catchupType ?? "auto"}`);
  }, [archive?.url, engine, state === "failed"]);
  // A stream hls.js could not open behind its edge plays live again rather than end on an error screen.
  useEffect(() => { if (state === "failed" && liveBehind > 0) setLiveBehind(0); }, [state, liveBehind]);

  // A recording from the guide plays in the same TV-box player as live, from the programme's start (as Android).
  const scrubFrom = archive ? SCRUB_FROM.get(archive.url) ?? openedAt(archive.url, archive.programme.start) : undefined;
  const programmes = guide.data.of(channel.id);

  // Position in a recording, read once a second.
  const [, setPosition] = useState(0);
  /** The same, the newest: the drawn one stands still under hidden controls. */
  const placeNow = useRef(0);
  const stateNow = useRef(state);
  stateNow.current = state;
  useEffect(() => {
    if (!archive) return;
    placeNow.current = 0;
    setPosition(0);
    let drawn = 0;
    const id = setInterval(() => {
      const el = video.current;
      if (!el || stateNow.current !== "playing") return; // opening again counts from the start: the place reached is kept
      const ms = el.currentTime * 1000;
      placeNow.current = ms;
      // Drawn each second only while the controls are on screen, else once a minute (the place kept for the next time).
      if (!hud.current.shown && Math.floor(ms / 60_000) === Math.floor(drawn / 60_000)) return;
      if (hud.current.step !== "seek" && Math.abs(ms - drawn) < INFO_TICK_MS - 500) return;
      drawn = ms;
      setPosition(ms);
    }, 1000);
    return () => clearInterval(id);
  }, [archive?.url]);

  // Live: how far behind the edge the picture is (hls.js knows its window; other engines are timed by the clock).
  const anchor = useRef<LiveAnchor | null>(null);
  const pausedAt = useRef<number | null>(null);
  const [, drawBehind] = useState(0);
  /** The same, the newest: under hidden controls nothing is drawn for it (a channel rewound redrew the whole player each second). */
  const behindNow = useRef(0);
  const setBehind = (v: number) => { behindNow.current = v; drawBehind(v); };
  const liveSeen = useRef<{ yes: boolean; duration: number }>({ yes: false, duration: 0 });
  useEffect(() => { liveSeen.current = { yes: false, duration: 0 }; }, [channel.id, archive?.url]);
  const isLive = (el: HTMLVideoElement): boolean => {
    const seen = liveSeen.current;
    if (!seen.yes && el.readyState > 0) {
      if (!Number.isFinite(el.duration) || (seen.duration > 0 && el.duration > seen.duration + 0.5)) seen.yes = true;
      else if (Number.isFinite(el.duration)) seen.duration = el.duration;
    }
    return seen.yes;
  };
  // hls.js plays a live stream some segments behind its window's end on its own: that distance, taken once the
  // picture runs, is the live edge here, so a fresh channel is not counted as rewound.
  const edge = useRef<number | null>(null);
  const measure = (el: HTMLVideoElement): number => {
    if (!isLive(el)) return 0;
    const w = liveWindow(el);
    if (!w) return (liveBehind > 0 ? liveBehind : 0) + lagBehind(anchor.current, Date.now() / 1000, el.currentTime);
    const raw = w.end - el.currentTime;
    if (edge.current === null && liveBehind === 0 && el.readyState >= 2 && !el.paused) edge.current = raw;
    return behindLive({ start: w.start, end: w.end - (edge.current ?? 0) }, el.currentTime);
  };
  useEffect(() => {
    const el = video.current;
    anchor.current = engine && el && !archive ? { wall: Date.now() / 1000, media: el.currentTime } : null;
    edge.current = null;
  }, [engine, archive?.url, channel.id]);
  useEffect(() => {
    setBehind(0);
    if (archive) return;
    const id = setInterval(() => { const el = video.current; if (!el) return; behindNow.current = measure(el); if (hud.current.shown) drawBehind(behindNow.current); }, 1000);
    return () => clearInterval(id);
  }, [archive?.url, channel.id, liveBehind]);

  // A film a playlist gives as a channel (state/finite.ts): its length in seconds, null for a live stream.
  const [filmLength, setFilmLength] = useState<{ of: string; s: number } | null>(null);
  const film = !archive && filmLength?.of === channel.url ? filmLength.s : null;
  /** How far it has played: opened again after a freeze it goes on from there. */
  const filmAt = useRef(0);
  const filmOpened = useRef(false);
  useEffect(() => { if (engine === null) filmOpened.current = true; }, [engine]);
  const filmFacts = useRef({ engine, guided: false });
  useEffect(() => {
    setFilmLength(null);
    filmAt.current = 0;
    if (archive || (channel.catchupDays ?? 0) > 0) return;
    const watch = new FiniteWatch();
    const id = setInterval(() => {
      const el = video.current;
      if (!el || stateNow.current !== "playing" || !filmFacts.current.engine) return;
      const s = watch.look({ duration: el.duration, at: el.currentTime, url: channel.url, ...filmFacts.current }, Date.now());
      if (s === null) { setFilmLength(null); return; }
      if (filmOpened.current && filmAt.current > 30 && filmAt.current < s - 10) el.currentTime = filmAt.current;
      else filmAt.current = el.currentTime;
      filmOpened.current = false;
      setFilmLength((cur) => (cur && cur.of === channel.url && Math.abs(cur.s - s) < 1 ? cur : { of: channel.url, s }));
    }, 1000);
    return () => clearInterval(id);
  }, [archive?.url, channel.url]);

  // What can be rewound: a channel with an archive, or an hls.js live stream (its window, or reopened behind).
  const canArchive = (channel.catchupDays ?? 0) > 0;
  // Once the picture is there, never beside the opening (#4331): it reads the same playlist, and a provider that allows
  // one connection held the channel back for it. Only a rewind needs the answer.
  // hls.js knows it without a request; for the TV's own player it is asked for when the viewer rewinds (scrub).
  useEffect(() => {
    const segment = canArchive && !archive && state === "playing" ? engineFacts()?.segmentSec : null;
    if (segment) knowSegment(channel.url, segment);
  }, [channel.url, canArchive, archive?.url, state]);
  const canShift = typeof MediaSource !== "undefined" && /\.m3u8(\?|$)/i.test(channel.url);
  const nowAtOpen = guide.data.nowNext(channel.id, Date.now()).now;
  /** Android: the timeline steps exist only with something to rewind and a guide to draw them on. */
  const canScrub = canArchive && (nowAtOpen !== null || scrubFrom !== undefined);
  filmFacts.current = { engine, guided: nowAtOpen !== null };
  /** The timeline is there: an archive to rewind, or a film with an end. */
  const canWind = canScrub || film !== null;

  // ---- The HUD's state (PlayerHud.kt) ----
  const [shown, setShown] = useState(true);
  const [step, setStep] = useState<Step>("info");
  // The same, written at once: two keys pressed faster than a render must see what the first one did.
  const hud = useRef<{ shown: boolean; step: Step; panel: PanelTab | null; passive: boolean; tools: boolean }>({ shown: true, step: "info", panel: null, passive: true, tools: false });
  // 2.6.0: the tiles' step opens on the recently watched row; ▼ there brings the tools in under it.
  const [toolsOpen, setToolsOpenState] = useState(false);
  const setToolsOpen = (v: boolean) => { hud.current.tools = v; setToolsOpenState(v); };
  /** The panel was opened by the "archive" key: it opens on the channel's programme. */
  const [panelArchive, setPanelArchive] = useState(false);
  /** Opened by the "All channels" key: the whole list, whatever category plays. */
  const [panelAll, setPanelAll] = useState(false);
  useEffect(() => { if (panel === null) { setPanelArchive(false); setPanelAll(false); } }, [panel]);
  const sheet = p.settingsOpen === true;
  const [dialog, setDialog] = useState<"aspect" | "sleep" | "audio" | "subs" | "about" | null>(null);
  // Zoom (OwnTVPlayer setZoomModeByUser): each channel starts at the default zoom unless one was picked for it.
  const [aspect, setAspect] = useState<ZoomMode>(() => channelZoom(channel, settings));
  useEffect(() => { setAspect(channelZoom(channel, settings)); }, [historyKey(channel), settings.zoomMode, settings.aspect]);
  const pickZoom = (z: ZoomMode) => { setAspect(z); keepChannelZoom(channel, z); };
  const hideTimer = useRef<ReturnType<typeof setTimeout>>();
  /** The tile that opened a dialog or the sheet, focused again when it closes. */
  const lastTile = useRef<string | null>(null);
  const inert = panel !== null || sheet || dialog !== null || suspended;

  // The clock of the controls runs only while they are on screen: under the channel list (or a dialog) they are hidden,
  // and a tick each second redrew the whole player with the list over it. Back on screen, it reads the time at once.
  const tick = freshTick(useTick(step === "seek" ? SEEK_TICK_MS : INFO_TICK_MS, shown && !inert), Date.now());
  // Seconds behind live and the moment on screen: the clock less that.
  // Behind the live picture, which is itself a few segments behind the clock (state/liveLag.ts).
  const offsetAt = (now: number) => behindAt(now, scrubFrom !== undefined ? { from: scrubFrom, position: placeNow.current, lag: liveLagKnown(channel.url) } : null, archive ? 0 : behindNow.current);
  const offsetSec = offsetAt(tick);

  // A run of ◀ ▶ presses: the seconds moved (+ toward live) from where it began; the counter shows it.
  const [run, setRun] = useState<{ moved: number; base: number; from: number } | null>(null);
  // The run as it stands (the presses read it at once); what is drawn follows it at most every RUN_PAINT_MS.
  const runRef = useRef<{ moved: number; base: number; from: number } | null>(null);
  const runPaint = useRef<{ at: number; timer?: ReturnType<typeof setTimeout> }>({ at: 0 });
  const putRun = (r: { moved: number; base: number; from: number } | null) => {
    runRef.current = r;
    const pp = runPaint.current;
    clearTimeout(pp.timer);
    const paint = () => { pp.at = Date.now(); setRun(runRef.current); };
    const wait = r ? RUN_PAINT_MS - (Date.now() - pp.at) : 0;
    if (wait <= 0) paint(); else pp.timer = setTimeout(paint, wait);
  };
  useEffect(() => () => clearTimeout(runPaint.current.timer), []);
  const runAt = useRef(0);
  /** The live picture's lag a rewind from live was counted with; null in the archive, whose place is known. */
  const runLag = useRef<number | null>(null);
  const repeat = useRef(0);
  const applyTimer = useRef<ReturnType<typeof setTimeout>>();
  useEffect(() => {
    if (!run) return;
    const id = setTimeout(() => putRun(null), SEEK_RUN_SHOW_MS + SCRUB_APPLY_MS);
    return () => clearTimeout(id);
  }, [run]);
  const watching = run ? Math.min(Date.now(), run.base + run.moved * 1000) : tick - offsetSec * 1000;
  /** The recorded moment on screen right now, also while nothing is drawn for it (hidden controls, a panel). */
  const momentNow = (): number | null => { const n = Date.now(); return archive ? n - offsetAt(n) * 1000 : null; };
  if (p.moment) p.moment.current = momentNow;
  // Where the archive is being watched, once a minute: the same programme opened again carries on from there.
  const watchedMinute = scrubFrom !== undefined && !run ? Math.floor(watching / 60_000) : null;
  useEffect(() => { if (watchedMinute !== null) keepArchivePlace(channel.id, watchedMinute * 60_000); }, [watchedMinute, channel.id]);
  const at = archive && scrubFrom !== undefined ? recordedAt(programmes, watching, archive.programme, channel.name, (a, b) => guide.data.loaded(a, b)) : programmeAt(programmes, watching);
  // Only the hours round now are kept in memory: the ones round the recorded moment are asked for, and again after a
  // panel that looked at another day.
  const recordedHour = archive && scrubFrom !== undefined && panel === null ? Math.floor(watching / 3_600_000) : null;
  useEffect(() => { if (recordedHour !== null) guide.data.need((recordedHour - 4) * 3_600_000, (recordedHour + 6) * 3_600_000); }, [recordedHour, channel.id, guide.data]);

  const wake = (busy = hud.current.step !== "info") => {
    clearTimeout(hideTimer.current);
    hideTimer.current = setTimeout(() => { hud.current.shown = false; setShown(false); }, busy ? BUSY_HIDE_MS : settings.osdSeconds * 1000);
  };
  // The info a channel shows by itself is only to read (2.6.0): the keys still do what they do with nothing on
  // screen, OK opens the controls.
  const show = (s: Step = "info", passive = s === "info") => {
    if (s !== "tiles") { lastTile.current = null; setToolsOpen(false); }
    hud.current.passive = passive; hud.current.shown = true; hud.current.step = s; setShown(true); setStep(s); wake(s !== "info");
  };
  const mouse = useRef(new PictureMouse());
  const exit = useRef(p.onExit);
  exit.current = p.onExit;
  const leaveNow = useRef(() => { hide(); exit.current(); });
  useWatchedInBar(channel.name, shown && !inert, leaveNow.current);
  const hide = () => { lastTile.current = null; clearTimeout(hideTimer.current); hud.current.shown = false; setShown(false); };
  // Every channel opened shows the info, which then goes by itself; a paused picture (TV-box) keeps it.
  useEffect(() => { const kept = keepKey(channel.id); show(kept ? "seek" : "info"); if (kept) setTimeout(() => focusFirst(document, kept), 60); return () => clearTimeout(hideTimer.current); }, [channel.id, archive?.url]);
  useEffect(() => { if (paused) { clearTimeout(hideTimer.current); hud.current.shown = true; setShown(true); } else if (shown) wake(); }, [paused]);
  useEffect(() => { if (inert) clearTimeout(hideTimer.current); else if (shown) wake(); }, [inert]);

  const toLive = () => {
    clearTimeout(applyTimer.current); // a rewind still waiting must not open over it
    putRun(null);
    if (archive) { p.onLive(); return; }
    setBehind(0);
    if (liveBehind > 0) setLiveBehind(0);
    else { const el = video.current; const w = el ? liveWindow(el) : null; if (el && w) { el.currentTime = w.end - (edge.current ?? 3); if (paused) togglePause(); } else retry(); }
  };
  /** Opens the moment [target] (wall clock): live at the edge, else the archive, else the live window behind. */
  // A finger or a mouse on the timeline (archive channels): the dot follows it, letting go plays from there, never
  // past now. The bar's own share of the programme is the place: [cur.start, cur.stop].
  /** The span the bar shows while seeking (set where the bar is drawn), for a finger let go on it. */
  const spanRef = useRef<{ from: number; to: number } | null>(null);
  const [drag, setDragState] = useState<number | null>(null);
  const dragRef = useRef<number | null>(null);
  const setDrag = (v: number | null) => { dragRef.current = v; setDragState(v); };
  const fracOf = (e: PointerEvent): number => {
    const box = (e.currentTarget as HTMLElement).getBoundingClientRect();
    return Math.max(0, Math.min(1, (e.clientX - box.left) / Math.max(1, box.width)));
  };
  const barDown = (e: PointerEvent, cur: Programme | null | undefined) => {
    if (film === null && (!canScrub || !cur)) return;
    e.stopPropagation();
    try { (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId); } catch { /* old engines */ }
    setDrag(fracOf(e)); haptic("tap"); wake(true);
  };
  const barMove = (e: PointerEvent) => { if (dragRef.current !== null) { e.stopPropagation(); setDrag(fracOf(e)); wake(true); } };
  const barUp = (e: PointerEvent, cur: Programme | null | undefined) => {
    if (dragRef.current === null || (film === null && !cur)) { setDrag(null); return; }
    e.stopPropagation();
    const f = fracOf(e);
    setDrag(null);
    if (film !== null || !cur) { windTo(f * (film ?? 0)); haptic("select"); wake(true); return; }
    const sp = spanRef.current;
    jumpTo(Math.min(Date.now(), sp ? sp.from + f * (sp.to - sp.from) : cur.start + f * (cur.stop - cur.start)));
    haptic("select");
    wake(true);
  };
  /** A place picked outright (a programme's start, a finger on the bar): the run of presses before it is over. */
  const jumpTo = (target: number) => { putRun(null); applyScrub(target); };
  /** The moment [target] lies in the recording on screen, and the TV says it can be wound to. */
  const inside = (target: number): boolean => {
    const el = video.current;
    if (!archive || scrubFrom === undefined || !el || el.ended) return false;
    const ranges: Array<[number, number]> = [];
    try { for (let i = 0; i < el.seekable.length; i++) ranges.push([el.seekable.start(i), el.seekable.end(i)]); } catch { return false; }
    return insidePiece((target - scrubFrom) / 1000, ranges);
  };
  const insideTimer = useRef<ReturnType<typeof setTimeout>>();
  useEffect(() => () => clearTimeout(insideTimer.current), [channel.id, archive?.url]);
  const applyScrub = (target: number, pieceOver = false) => {
    clearTimeout(applyTimer.current);
    clearTimeout(insideTimer.current);
    const now = Date.now();
    if (target >= now - LIVE_EDGE_S * 1000) { toLive(); return; }
    const back = `${Math.round((now - target) / 60_000)} min back`;
    if (canArchive) {
      let found = scrubUrl(channel, programmes, target, now);
      // The very address that plays now (an Xtream minute, a programme's start over again): opened "again" it changed nothing.
      // Wound inside what plays; where that cannot be, back is this piece from its start and forward the next minute.
      const el = video.current;
      if (found && archive && found.url === archive.url && scrubFrom !== undefined && el) {
        const goal = Math.max(0, (target - scrubFrom) / 1000);
        const does = pieceOver ? "next" : sameAddress(goal, el.currentTime, seekable(el, goal));
        if (does === "stay") return;
        if (does === "seek") { const over = el.ended; el.currentTime = goal; if (over) void el.play()?.catch?.(() => undefined); } else if (does === "reopen") retry(true);
        if (does !== "next") { placeNow.current = does === "seek" ? goal * 1000 : 0; setPosition(placeNow.current); return; }
        target += 60_000;
        if (target >= now - LIVE_EDGE_S * 1000) { toLive(); return; }
        found = scrubUrl(channel, programmes, target, now);
      }
      // Another minute of the recording that plays: wound to, not opened anew.
      if (found && el && !pieceOver && inside(target)) {
        const goal = (target - (scrubFrom as number)) / 1000, there = found;
        el.currentTime = goal;
        if (el.paused || el.ended) void el.play()?.catch?.(() => undefined);
        placeNow.current = goal * 1000; setPosition(placeNow.current);
        insideTimer.current = setTimeout(() => {
          const at = el.currentTime;
          if (!el.seeking && el.readyState >= 2 && at >= goal - 15 && at <= goal + INSIDE_WAIT_MS / 1000 + 15) return;
          note("seek", "not wound inside the recording: opened anew");
          SCRUB_FROM.set(there.url, openedAt(there.url, target)); p.onArchive(there.programme, there.url);
        }, INSIDE_WAIT_MS);
        return;
      }
      // How the moment was opened, for a report: the programme on air from its start, or a past one; the address's form only.
      note("seek", `${back}: ${found ? (found.programme.stop > now ? "programme on air" : "archive") : "no archive address"}, catchup ${channel.catchupType ?? "auto"}${found ? `, ${addressForm(found.url)}` : ""}`);
      if (found) { SCRUB_FROM.set(found.url, openedAt(found.url, target)); p.onArchive(found.programme, found.url); }
      return;
    }
    const el = video.current;
    if (!el) return;
    const desired = (now - target) / 1000;
    const w = liveWindow(el);
    note("seek", `${back}: ${w ? "live window" : canShift ? "timeshift" : "nothing to rewind"}`);
    if (w) { el.currentTime = Math.max(w.start, w.end - (edge.current ?? 0) - desired); setBehind(measure(el)); }
    else if (canShift) setLiveBehind(Math.round(desired));
  };
  lostRef.current = (s) => {
    if (!archive || scrubFrom === undefined || !canArchive) return;
    const found = scrubUrl(channel, programmes, scrubFrom + s * 1000, Date.now());
    if (found && found.url !== archive.url) applyScrub(scrubFrom + s * 1000);
  };
  /** How fast the presses come: held (the key's repeats) or quick presses raise the step (archiveSeek.ts). */
  const seekLevel = useRef({ at: 0, level: 0, since: 0 });
  // A film is wound inside itself: the bar follows the presses, the picture goes there once they rest.
  const [filmRun, setFilmRunState] = useState<{ from: number; to: number } | null>(null);
  const filmRunNow = useRef<{ from: number; to: number } | null>(null);
  const setFilmRun = (r: { from: number; to: number } | null) => { filmRunNow.current = r; setFilmRunState(r); };
  /** Settings > seek step, as a film of the library (VodPlayer). */
  const seekStepS = Math.max(1, settings.seekStep || 10);
  const windTo = (s: number) => {
    clearTimeout(applyTimer.current);
    setFilmRun(null);
    const el = video.current;
    if (!el || film === null) return;
    const to = Math.max(0, Math.min(s, film - 1));
    filmAt.current = to;
    el.currentTime = to;
  };
  const windFilm = (length: number, back: boolean, rep: number) => {
    const now = Date.now();
    const lv = seekLevel.current;
    const gap = now - lv.at;
    const held = rep > 0 && gap < HOLD_GAP_MS;
    if (!held) { lv.since = now; lv.level = gap <= QUICK_PRESS_MS ? lv.level + 1 : 0; }
    lv.at = now;
    const by = held ? holdStepSec(now - lv.since, gap, seekStepS) : archiveStepSec(lv.level, seekStepS);
    const from = filmRunNow.current ?? { from: video.current?.currentTime ?? 0, to: video.current?.currentTime ?? 0 };
    const to = Math.max(0, Math.min(length - 1, from.to + (back ? -by : by)));
    setFilmRun({ from: from.from, to });
    clearTimeout(applyTimer.current);
    applyTimer.current = setTimeout(() => windTo(to), FILM_APPLY_MS);
    show("seek");
  };
  const scrub = (back: boolean, rep: number, fixedStep?: number) => {
    if (film !== null) { windFilm(film, back, rep); return; }
    if (!canScrub) { wake(true); return; }
    const now = Date.now();
    const run = runRef.current;
    const fresh = !run || now - runAt.current > SEEK_RUN_SHOW_MS;
    // On live, forward has nowhere to go: nothing is opened again.
    // The time and the place of this very press, not of the last draw (nothing is drawn under hidden controls).
    const offsetNow = offsetAt(now);
    if (!back && fresh && offsetNow <= 1 && !archive) { wake(true); return; }
    const lv = seekLevel.current;
    // Held: the pace grows with the time the key is down (holdSpeed); pressed again and again: a step per press, larger
    // when the presses come quickly (archiveStepSec).
    const gap = now - lv.at;
    const held = rep > 0 && gap < HOLD_GAP_MS;
    if (!held) { lv.since = now; lv.level = gap <= QUICK_PRESS_MS ? lv.level + 1 : 0; }
    lv.at = now;
    const stepBase = liveRewindStepOf(settings);
    const wide = fixedStep ?? (held ? holdStepSec(now - lv.since, gap, stepBase) : archiveStepSec(lv.level, stepBase));
    const reach = Math.max(0, (channel.catchupDays ?? 0) * 86_400 - REACH_MARGIN_S);
    // From the live picture, not the clock: it is a few segments behind (state/liveLag.ts).
    const base = fresh ? now - offsetNow * 1000 - (scrubFrom !== undefined || !archive ? liveLagKnown(channel.url) : 0) : (run as { base: number }).base;
    const startOff = fresh ? offsetNow : (run as { from: number }).from;
    if (fresh) {
      runLag.current = archive ? null : liveLagKnown(channel.url);
      if (!archive) void measureLiveLag(channel.url);
    }
    // The target counts from where the run is already heading, so quick presses are not lost.
    const fromOff = fresh ? offsetNow : startOff - (run as { moved: number }).moved;
    const stepS = back || fixedStep !== undefined ? wide : approachStep(wide, fromOff, stepBase, held ? gap / 1000 : 1);
    const toOff = archiveSeekTarget(fromOff, stepS, back, reach, held);
    const moved = startOff - toOff;
    runAt.current = now;
    putRun({ moved, base, from: startOff });
    clearTimeout(applyTimer.current);
    // The lag may have been read while the presses came to rest.
    const late = () => (runLag.current === null ? 0 : liveLagKnown(channel.url) - runLag.current);
    applyTimer.current = setTimeout(() => (toOff === 0 ? toLive() : applyScrub(base + moved * 1000 - late())), toOff !== 0 && inside(base + moved * 1000) ? FILM_APPLY_MS : SCRUB_APPLY_MS);
    show("seek");
  };
  // Another channel before the presses came to rest: the moment picked was the channel before's, and its archive opened
  // under the new one's name.
  useEffect(() => () => { clearTimeout(applyTimer.current); if (runRef.current) putRun(null); if (filmRunNow.current) setFilmRun(null); }, [channel.id]);
  // A piece of the archive ran out: the next one, from where it ended.
  useEffect(() => {
    const el = video.current;
    if (!el || scrubFrom === undefined) return;
    const onEnded = () => applyScrub(pieceAfter(scrubFrom + el.currentTime * 1000, archive?.programme.stop ?? 0), true);
    el.addEventListener("ended", onEnded);
    return () => el.removeEventListener("ended", onEnded);
  }, [scrubFrom, archive?.url]);

  // OK on the picture. A live pause on an engine without a live window resumes by reopening the stream as far
  // behind as the pause lasted, so nothing of the programme is missed (Android's timeshift).
  const playPause = () => {
    const el = video.current;
    if (film !== null) { togglePause(); return; } // it waits where it is
    if (!archive && el && !paused) pausedAt.current = Date.now() / 1000;
    if (!archive && el && paused && pausedAt.current !== null && !liveWindow(el) && canShift) {
      const lag = measure(el) + (Date.now() / 1000 - pausedAt.current);
      pausedAt.current = null;
      if (lag > LIVE_EDGE_S) { setLiveBehind(Math.round(lag)); return; }
    }
    togglePause();
  };
  /** True when [t] seconds is in what the element can seek to now (a VOD-like HLS archive: all of it; raw TS: what came). */
  const seekable = (el: HTMLVideoElement, t: number) => {
    for (let i = 0; i < el.seekable.length; i++) if (t >= el.seekable.start(i) && t <= el.seekable.end(i)) return true;
    return false;
  };
  // The controls come up: the clock under them is this second's, not the one last drawn.
  useEffect(() => { if (!shown) return; if (archive) setPosition(placeNow.current); else drawBehind(behindNow.current); }, [shown, step]);

  // ---- Direct tune: the digits pick a channel by its number in the list (PlayerHud.kt:390-490) ----
  const [digits, setDigits] = useState("");
  const [tuneNote, setTuneNote] = useState<{ digits: string; error: string } | { channel: Channel; n: number } | null>(null);
  const tuneTimer = useRef<ReturnType<typeof setTimeout>>();
  // Playing from Favourites (or with numbers per category) the numbers are places in this list, and the digits tune in it.
  const favList = useMemo(() => channels.length < catalog.length && channels.every((c) => isFavorite(p.favorites, c)) && channels.length === catalog.filter((c) => isFavorite(p.favorites, c)).length, [channels, catalog, p.favorites]);
  const ownNumbers = settings.numberPerGroup === true || favList;
  const submit = (d: string) => {
    clearTimeout(tuneTimer.current);
    setDigits("");
    const n = Number(d);
    // The number is the one shown on the screens: the place in the whole playlist, or in this list when that is chosen.
    const wide = !ownNumbers && catalog.length > 0;
    const c = n >= 1 ? (wide ? catalog : channels)[n - 1] : undefined;
    if (!c) { setTuneNote({ digits: d, error: t("tbNotFound") }); return; }
    setTuneNote({ channel: c, n });
    if (c.id !== channel.id) p.onPick(c, wide && !channels.some((x) => x.id === c.id) ? catalog : channels);
  };
  const digit = (n: number) => {
    const d = digits + String(n);
    clearTimeout(tuneTimer.current);
    setTuneNote(null);
    if (d.length >= MAX_DIRECT_TUNE_DIGITS) { submit(d); return; }
    setDigits(d);
    tuneTimer.current = setTimeout(() => submit(d), DIRECT_TUNE_TIMEOUT_MS);
  };
  // The result stays until the new picture plays (at most 8 s), then 1.5 s more.
  useEffect(() => {
    if (!tuneNote) return;
    const wait = "channel" in tuneNote && state === "loading" ? 8_000 : DIRECT_TUNE_FEEDBACK_MS;
    const id = setTimeout(() => setTuneNote(null), wait);
    return () => clearTimeout(id);
  }, [tuneNote, state]);
  useEffect(() => { if (inert) { clearTimeout(tuneTimer.current); setDigits(""); } }, [inert]);
  useEffect(() => () => clearTimeout(tuneTimer.current), []);

  /**
   * The next channel the way the viewer goes is readied while this one plays, by one of two that never take the same
   * address: an Xtream account with a connection to spare has its list and first piece fetched (warmNext.ts), a slow
   * server with no login in the address is only woken (wake.ts).
   */
  const zapWay = useRef<1 | -1>(1);
  const quiet = state === "playing" && !archive && !panel && !liveBehind;
  useEffect(() => {
    const n = p.channels.length;
    const next = quiet && n > 1 ? p.channels[(p.index + zapWay.current + n) % n] : undefined;
    if (!next) return;
    const callOff = warmNext(next, channel, settings.engine);
    streamWarmer.soon(next.url, next.headers, WARM_NEXT_MS);
    return () => { callOff(); streamWarmer.forget(); };
  }, [quiet, channel.id, p.channels, settings.engine]);
  // What is ready for the channel that opens stays; anything else is let go, also when this one stalls or a panel opens.
  useEffect(() => { warmOnly(target.url); }, [target.url, quiet]);
  useEffect(() => () => warmOnly(null), []);
  const zapAt = useRef(0);
  // The channel is on screen: a held CH+ goes on from here, or the steps a slow TV could not draw went on after the key was up.
  useEffect(() => { zapAt.current = Date.now(); }, [channel.id]);
  const zap = (d: number, rep = 0) => {
    if (!heldZapDue(rep, Date.now() - zapAt.current)) return;
    zapAt.current = Date.now();
    clearTimeout(tuneTimer.current);
    setDigits("");
    putRun(null);
    zapWay.current = d < 0 ? -1 : 1;
    p.onStep(d);
    show("info");
  };
  const previous = p.recents.find((c) => c.id !== channel.id) ?? null;
  const goPrevious = () => {
    if (!previous) return;
    hide();
    p.onPick(previous, channels.some((c) => c.id === previous.id) ? channels : catalog);
  };

  // ---- Panels ----
  const startOfPanel = useRef<{ c: Channel; list: readonly Channel[]; at: number | null } | null>(null);
  const openPanel = (kind: PanelTab) => {
    if (kind === "history" && p.recents.length === 0) return; // nothing is drawn for an empty history
    hide();
    startOfPanel.current = null;
    hud.current.panel = kind;
    backOpened.current = Date.now() - backAt.current < 200;
    setPanel(kind);
  };
  const closePanel = () => {
    const start = startOfPanel.current;
    startOfPanel.current = null;
    hud.current.panel = null;
    setPanel(null);
    // Back after previewing others: the channel that was on when the panel opened plays again, its recording from
    // where it was (it came back live, the place lost: #4620).
    if (!start || start.c.id === channel.id) return;
    p.onPick(start.c, start.list);
    const back = start.at !== null ? leftArchive(start.c, guide.data.of(start.c.id), start.at) : null;
    if (back) p.onArchive(back.programme, back.url);
  };

  // ---- Sleep timer ----
  const [sleepAt, setSleepAt] = useState<number | null>(null);
  useEffect(() => {
    if (sleepAt === null) return;
    const id = setInterval(() => { if (Date.now() >= sleepAt) { setSleepAt(null); p.onExit(); } }, 5_000);
    return () => clearInterval(id);
  }, [sleepAt]);

  // ---- Recording (the Windows app only), the mini window and full screen where they exist ----
  const recId = channelKey(channel);
  const recording = useRecording(recId);
  const canRecord = !archive && desktopWith("record") !== null;
  const toggleRecord = () => {
    const now = at.now;
    if (recording) stopRecording(recId);
    else startRecording(recId, channel.url, now ? `${channel.name} ${now.title}` : channel.name, channel.headers ?? {}, now?.stop ?? null);
  };
  const canPip = canPipHere();
  const pip = () => { video.current?.requestPictureInPicture().catch(() => undefined); };
  const favorite = isFavorite(p.favorites, channel);

  // The TV's own decoder tells no audio tracks (Chromium keeps audioTracks behind a flag): the master playlist does.
  // Asked for with the buttons on screen, not beside every picture: it is one more connection, and a provider that
  // allows one cut the picture for it.
  /** Only the subtitles an LG TV found inside the stream; the ones the playlist names are switched by hls.js. */
  const tvSubs = tracks.subs.length > 0 && tracks.subs.every((x) => x.id >= LG_SUBTITLE_BASE);
  const soundAsked = shown && step === "tiles";
  useEffect(() => {
    if (!soundAsked) return;
    // Any address, not only one ending in .m3u8 (#822): the start of the answer tells whether it is a playlist.
    if (state !== "playing" || engine !== "native" || (tracks.audio.length > 1 && tracks.subs.length > 0 && !tvSubs)) return;
    let live = true;
    fetchRenditions(target.url, target.headers).then((found) => { if (!live) return; if (found.audio.length > 1) setRenditions(found.audio); if (found.subs.length > 0) setSubRenditions(found.subs); }).catch(() => undefined);
    return () => { live = false; };
  }, [state, engine, target.url, soundAsked]);
  useEffect(() => {
    if (!pendingSub || engine !== "hlsjs" || tracks.subs.length === 0) return;
    const { track } = pendingSub;
    const want = track && tracks.subs.find((t) => t.label === track.label && t.lang === track.lang);
    if (want || !track) selectSubtitle(want ?? null);
    setPendingSub(null);
  }, [pendingSub, engine, tracks.subs]);
  const audioList = tracks.audio.length > 1 ? tracks.audio : renditions;
  const hlsSubs = engine === "native" && subRenditions.length > 0 && (tracks.subs.length === 0 || tvSubs);
  const subList = hlsSubs ? subRenditions : tracks.subs;
  // Samsung, a stream the page's decoder plays without telling its sound (no HLS playlist to read): AVPlay can.
  // Any stream, HLS included (#917): a second sound muxed into the picture's own stream is listed by no playlist and
  // switched by neither the page's decoder nor hls.js; Samsung's own player can.
  const askSound = useSoundAsk({ of: target.url, state, engine, tracks: audioList, toAvplay: () => setEngineOverride("avplay"), open: () => setDialog("audio") });

  // The tiles (PlayerHud.kt:883-912), each only where it can work here.
  const allTiles: TileDef[] = [
    { id: "tb-guide", icon: "epg", label: t("tbGuide"), run: () => { hide(); p.onGo("guide"); } },
    { id: "tb-list", icon: "list", label: t("tbChannels"), run: () => openPanel("channels") },
    ...(p.recents.length > 0 ? [{ id: "tb-history", icon: "history" as IconName, label: t("tbHistory"), run: () => openPanel("history") }] : []),
    ...(previous ? [{ id: "tb-prev", icon: "skip_previous" as IconName, label: t("tbPrevChannel"), run: goPrevious }] : []),
    { id: "tb-fav", icon: favorite ? "favorite_fill" : "favorite", label: t(favorite ? "tbFavorited" : "tbFavorite"), run: () => p.onFav(channel), active: favorite },
    ...(canRecord ? [{ id: "tb-rec", icon: "record" as IconName, label: t(recording ? "tbRecordStop" : "tbRecord"), run: toggleRecord, active: recording }] : []),
    // Audio with a choice to make (more than one track), subtitles with any (PlayerHud.kt:903-904).
    ...(showAudioTile(audioList) ? [{ id: "tb-audio", icon: "volume_high" as IconName, glyph: "audio" as const, label: t("pfAudio"), run: () => setDialog("audio") }]
      : askSound ? [{ id: "tb-audio", icon: "volume_high" as IconName, glyph: "audio" as const, label: t("pfAudio"), run: askSound }] : []),
    ...(showSubtitleTile(subList) ? [{ id: "tb-subs", icon: "info" as IconName, glyph: "subtitle" as const, label: t("pfSubtitles"), run: () => setDialog("subs") }] : []),
    ...(at.now ? [{ id: "tb-about", icon: "info" as IconName, label: t("sa_settings_live_key_action_describe"), run: () => setDialog("about") }] : []),
    { id: "tb-search", icon: "search", label: t("navSearch"), run: () => { hide(); p.onGo("search"); } },
    { id: "tb-library", icon: "movies", label: t("tbLibrary"), run: () => { hide(); p.onGo("kino"); } },
    ...(p.onOpenSettings ? [{ id: "tb-settings", icon: "settings" as IconName, label: t("navSettings"), run: () => { hide(); p.onOpenSettings?.(); } }] : []),
    ...(canPip ? [{ id: "tb-mini", icon: "pip" as IconName, label: t("tbMini"), run: () => { hide(); pip(); } }] : []),
    ...(settings.multiview && !archive ? [{ id: "tb-mv", icon: "grid" as IconName, label: t("tbMultiview"), run: () => { hide(); p.onMultiview(channel); } }] : []),
    { id: "tb-sleep", icon: "clock", label: t("tbSleep"), run: () => setDialog("sleep"), active: sleepAt !== null },
    ...(full ? [{ id: "tb-full", icon: (full.on ? "fullscreen_exit" : "fullscreen") as IconName, label: t(full.on ? "fullScreenExit" : "fullScreen"), run: full.toggle }] : []),
    { id: "tb-aspect", icon: "aspect", label: t("tbAspect"), run: () => setDialog("aspect") },
    // Straight out of the app, without the menu first (Android 26f5da32).
    ...(canExit() ? [{ id: "tb-exit", icon: "power" as IconName, label: t("sa_common_exit"), run: () => { hide(); p.onExit(); exitApp(); } }] : []),
  ];
  // Every button switched off: no row at all, the whole set came back instead (#5513).
  // A mouse has no Back key: on a computer the way out of the channel stands first in the row, always.
  const wayOut: TileDef[] = desktop() ? [{ id: "tb-back", icon: "back", label: t("wzBack"), run: () => { hide(); p.onExit(); } }] : [];
  const tiles = [...wayOut, ...arrangeTiles(allTiles, settings.playerTiles ?? [], settings.playerTilesOff ?? [])];
  const firstTile = (tiles[wayOut.length] ?? tiles[0])?.id;
  // 2.6.0 TvBoxRecentRow: the guide, the history, then up to 10 channels watched before this one.
  const recentRow = p.recents.filter((c) => c.id !== channel.id).slice(0, RECENT_MAX);
  const rowCards: RowCard[] = recentRow.length === 0 || !settings.playerRecents ? [] : [
    ...leadTiles(settings.playerTiles ?? [], settings.playerTilesOff ?? []).map((id): RowCard => (
      id === "tb-guide" ? { id: "tr-guide", icon: "epg", label: t("tbGuide"), run: () => { hide(); p.onGo("guide"); } }
        : id === "tb-list" ? { id: "tr-list", icon: "list", label: t("tbChannels"), run: () => openPanel("channels") }
          : { id: "tr-history", icon: "history", label: t("tbHistory"), run: () => openPanel("history") })),
    ...recentRow.map((c, i): RowCard => ({ id: `tr-${i}`, channel: c, label: c.name, run: () => { hide(); p.onPick(c, channels.some((x) => x.id === c.id) ? channels : catalog); } })),
  ];
  // The keys under the timeline (Android TvBoxTransport): |◀ ◀◀ ⏸ ▶▶ ▶| in the middle, "С начала" and ЭФИР on the
  // right, record after them. Only a channel with an archive has the row (canScrub).
  const startOver = () => { if (film !== null) windTo(0); else if (at.now) jumpTo(at.now.start); wake(true); };
  const transport: Array<{ id: string; icon: string; label: string; run: (rep: number) => void; active?: boolean }> = [
    { id: "tp-prev", icon: "prev", label: t("tbPrevChannel"), run: () => {
      // Some way in: back to this programme's start; at its start, the one before.
      const into = at.now ? (watching - at.now.start) / 1000 : null;
      const before = programmes.filter((x) => x.stop <= (at.now?.start ?? watching)).pop();
      const to = into !== null && into > PROGRAMME_START_GRACE_S ? (at.now as { start: number }).start : before?.start;
      if (to !== undefined) jumpTo(to);
      wake(true);
    } },
    { id: "tp-back", icon: "back", label: "◀◀", run: (r) => scrub(true, r) },
    { id: "tp-pause", icon: paused ? "play" : "pause", label: paused ? "▶" : "⏸", run: () => { playPause(); wake(true); } },
    { id: "tp-fwd", icon: "fwd", label: "▶▶", run: (r) => scrub(false, r) },
    { id: "tp-next", icon: "next", label: t("tbGoLive"), run: () => {
      const next = programmes.find((x) => x.start > watching);
      if (next && next.start < Date.now()) jumpTo(next.start); else toLive();
      wake(true);
    } },
    { id: "tp-start", icon: "restart", label: t("playerStartOver"), run: startOver },
    { id: "tp-live", icon: "live", label: t("tbLive"), run: () => { if (archive || offsetSec > 1) toLive(); else if (runRef.current) { clearTimeout(applyTimer.current); putRun(null); } wake(true); } },
    ...(canRecord ? [{ id: "tp-rec", icon: "record", label: t(recording ? "tbRecordStop" : "tbRecord"), run: () => { toggleRecord(); wake(true); }, active: recording }] : []),
  ];
  // A film has no programmes and no live edge: back, pause, forward, and its start.
  const keysMid = film !== null ? transport.filter((x) => /^tp-(back|pause|fwd)$/.test(x.id)) : transport.slice(0, 5);
  const keysEnd = film !== null ? transport.filter((x) => x.id === "tp-start") : transport.slice(5);
  // The row opens on its first tile; back from a tile's dialog, the focus returns to that tile.
  useEffect(() => {
    if (!shown || step !== "tiles" || inert) return;
    const onRow = rowCards.length > 0 && !toolsOpen && !lastTile.current;
    const id = onRow ? rowCards[0]?.id : lastTile.current && tiles.some((x) => x.id === lastTile.current) ? lastTile.current : firstTile;
    lastTile.current = null;
    if (id) setTimeout(() => focusFirst(document, id), 16);
  }, [shown, step, inert, toolsOpen]);
  // The timeline step lands on pause (2.6.0).
  // The timeline step lands on the bar itself (#674): ◀ ▶ there wind; ▼ goes down to the keys under it.
  useEffect(() => { if (shown && step === "seek" && !inert) setTimeout(() => focusFirst(document, keepKey(channel.id) ?? "tp-bar"), 16); }, [shown, step, inert]);
  const runTile = (x: TileDef) => { lastTile.current = x.id; x.run(); };

  // ---- Remote keys. Capture phase: the player decides first; a panel, a dialog or the sheet takes its own. ----
  const okDownOn = useRef<string | null>(null);
  const lastKeyDown = useRef(false);
  const okJobHeld = useRef(false);
  /** When Back was last pressed before this press, wherever it went (a list it opened, a window). */
  const backBefore = useRef(0);
  const backAt = useRef(0);
  /** The list on screen was opened by Back: Back again goes on out of the player, not round in a circle. */
  const backOpened = useRef(false);
  /** Runs the job the viewer gave a key; false when it cannot run here, so the key keeps its usual one (runLiveKey). */
  const runLiveJob = (job: LiveJob, first: boolean, rep: number): boolean => {
    const can: Partial<Record<LiveJob, () => void>> = {
      info: () => show("tiles"),
      list: () => openPanel("channels"),
      all: () => { setPanelAll(true); openPanel("channels"); },
      history: () => openPanel("history"),
      next: () => zap(1, rep),
      previous: () => zap(-1, rep),
      last: goPrevious,
      pause: () => { playPause(); show("info"); },
      // 2.7.2 "Description": the programme on air, its whole text.
      describe: () => setDialog("about"),
      // Opens the stream again at once, for a picture stuck before the player gives up on it by itself.
      restart: () => retry(),
      // The channel's programme with its archive (#3459): offered in the list, but the arrows did nothing with it.
      archive: () => { setPanelArchive(true); openPanel("channels"); },
      // "TV guide": the guide itself, on the channel being watched, as on Android (the channel's programme is the job above).
      guide: () => { hide(); p.onGo("guide"); },
      live: () => { if (archive || offsetAt(Date.now()) > 1) toLive(); show("info"); },
      nothing: () => undefined,
      ...(canWind ? { rewind: () => scrub(true, rep, liveRewindStepOf(settings)), forward: () => scrub(false, rep, liveRewindStepOf(settings)) } : {}),
    };
    // The rest are the buttons under the picture: there when the button is (a second sound track, several channels at once).
    const tile = LIVE_JOB_TILES[job];
    const run = can[job] ?? (tile ? allTiles.find((x) => x.id === tile)?.run : undefined);
    if (!run) return false;
    if (first || liveJobRepeats(job)) run();
    return true;
  };
  useEffect(() => {
    const swallow = (e: KeyboardEvent) => { e.stopPropagation(); e.preventDefault(); };
    const onKey = (e: KeyboardEvent) => {
      if (isBack(e) && !e.repeat) { backBefore.current = backAt.current; backAt.current = Date.now(); }
      if (suspended || panel !== null || hud.current.panel !== null) return; // the panel's own handler runs after this one
      // The volume and the mute keys are the TV's own: the first press changes the sound, the player shows nothing and takes nothing.
      if (isVolumeKey(e)) return;
      const shown = hud.current.shown;
      const step = hud.current.step;
      const back = isBack(e);
      if (sheet) return; // the Settings sheet answers its own keys, Back included
      if (dialog) {
        if (back) { swallow(e); setDialog(null); }
        return;
      }
      const k: RemoteKey | null = remoteKey(e);
      const rep = e.repeat ? ++repeat.current : (repeat.current = 0);
      // Digits are taken whatever is on screen (direct tune), at the live edge of a channel, while Settings › typed
      // channel numbers is on (OwnTVShell.kt:2080 onTuneToNumber = directTuneEnabled && …); off, they do nothing.
      if (k !== null && typeof k === "object") {
        swallow(e);
        if (settings.directTune && !archive && state !== "failed" && offsetSec <= 1 && !e.repeat) digit(k.digit);
        return;
      }
      // A held Back is not a new Back (installDpad counts the repeats: about a second closes the app).
      if (back && e.repeat) return;
      // Digits waiting: OK submits them at once. Back is not handled here (Android): it leaves like any Back.
      if (digits !== "" && k === "ok") { swallow(e); submit(digits); return; }
      // The channel keys belong to the player for its whole life.
      if (k === "chUp" || k === "next") { swallow(e); zap(1, rep); return; }
      if (k === "chDown" || k === "prev") { swallow(e); zap(-1, rep); return; }
      // The remote's own "last channel" key is a Remote buttons shortcut (RemoteShortcuts factory binding): off with the
      // switch, and it runs when the key comes up (PlayerHud.kt shortcutKeyCode).
      if (k === "lastChannel") { if (settings.chNav) { swallow(e); lastKeyDown.current = true; } return; }
      // The error screen has its own Retry; Back leaves the player.
      if (state === "failed") {
        if (back) { swallow(e); p.onExit(); return; }
        if (k === "ok") return; // the focused Retry is pressed
        if (k === "up" || k === "down" || k === "left" || k === "right") swallow(e);
        return;
      }

      // The green button: the whole programme of the channel being watched, its days with the archive (asked for on
      // Samsung; the same screen as the "Programme archive" job of Remote buttons).
      if (k === "green") { swallow(e); if (!e.repeat) { setPanelArchive(true); openPanel("channels"); } return; }

      // The remote's own rewind and fast-forward move through the archive, whatever is on screen (they did nothing here).
      if ((k === "rewind" || k === "forward") && canWind) { swallow(e); scrub(k === "rewind", rep); return; }

      // The info that came up by itself (2.6.0): OK opens the tiles, any arrow does what it does with nothing on screen.
      if (shown && step === "info" && hud.current.passive && k === "ok" && !liveKeyIsCustom(settings.liveKeys, "ok")) {
        swallow(e);
        if (!e.repeat) show("tiles");
        return;
      }
      // The space bar pauses at once, whatever is on screen (a TV shows the info first).
      if (k === "playPause" && desktop()) { swallow(e); if (!e.repeat) playPause(); return; }
      const passiveArrow = shown && step === "info" && hud.current.passive && (k === "up" || k === "down" || k === "left" || k === "right");
      if (passiveArrow) hide();
      const hidden = !shown || passiveArrow;
      // The jobs the viewer gave OK and the arrows (Settings > Remote buttons, PlayerHud.kt:660-770).
      if (!back && (k === "ok" || k === "up" || k === "down" || k === "left" || k === "right") && liveKeyFree(!hidden, step, k)) {
        const name: LiveKeyName = k;
        if (liveKeyIsCustom(settings.liveKeys, name)) {
          swallow(e);
          // OK runs when it is let go: a list it opens would take the release as its own OK. The arrows run at once.
          if (name === "ok") { okJobHeld.current = true; return; }
          // No such job here (nothing to rewind, say): the key keeps its usual job, below.
          if (runLiveJob(liveKeyJob(settings.liveKeys, name), !e.repeat, rep)) return;
        }
      }
      if (back) {
        swallow(e);
        // Nothing on screen: Back goes out to the channels screen, as in 2.9.5 and on Android; ◀ is the panel over
        // the picture. Both opening the panel left viewers with no way to their own list (#3967, #4005).
        // Given a job of its own (#4927), it does that; twice in a row it leaves all the same.
        const twice = liveKeyIsCustom(settings.liveKeys, "back") && backLeaves(settings.liveKeys, backBefore.current, Date.now());
        if (hidden || twice) { if (archive || film !== null || backLeaves(settings.liveKeys, backBefore.current, Date.now()) || !runLiveJob(liveKeyJob(settings.liveKeys, "back"), true, 0)) p.onExit(); }
        else if (step === "seek") show("info");
        else hide(); // the info, and the row under it: everything goes at once (2.6.0)
        return;
      }
      if (hidden) {
        swallow(e);
        // Settings › remote keys (#696): a key given its own job does that, whatever is usual.
        const own = k === "ok" || k === "up" || k === "down" || k === "left" || k === "right" ? settings.liveKeys[k] : undefined;
        if (own && runLiveJob(liveKeyJob(settings.liveKeys, k as LiveKeyName), !e.repeat, rep)) return;
        // ▲ ▼ change channel, a recording included (Android: canZap && isLive, the channel being live content).
        if (k === "up") { zap(1, rep); return; }
        if (k === "down") { zap(-1, rep); return; }
        if (k === "left" || k === "right") {
          // Outside the timeline ◀ ▶ open the lists (Android 7eef6e97); the setting "Left and right rewind live TV"
          // makes them scrub a channel that has an archive and a guide, and so does being in its archive already
          // (Android 2.8.6: the keys move through it at once, without OK and the bar).
          if (film !== null || (settings.liveLeftRightRewinds || offsetAt(Date.now()) > 1) && canScrub && programmes.length > 0) scrub(k === "left", rep);
          else openPanel(k === "left" ? "channels" : "history");
          return;
        }
        if (k === "channelList") { openPanel("channels"); return; }
        // OK: the controls at once, with an archive or without (#3142): ▲ goes on to the timeline, ▼ to the buttons.
        if (k === "ok") { if (!e.repeat) show("tiles", false); return; }
        if (!e.repeat) show("info"); // any other key shows the info
        return;
      }
      if (k === "playPause" || k === "play" || k === "pause") { swallow(e); if (!e.repeat) playPause(); wake(); return; }
      // Stop is the media session's "silence it": a pause the viewer can undo (PlaybackSession.kt onStop).
      if (k === "stop") { swallow(e); if (!e.repeat && !paused) playPause(); wake(); return; }
      if (step === "tiles") {
        const focused = (document.activeElement as HTMLElement | null)?.dataset.focus ?? "";
        const onRow = focused.startsWith("tr-");
        const ids = (onRow ? rowCards : tiles).map((x) => x.id);
        const at = ids.indexOf(focused);
        // No button to go to: OK puts the info away, the other keys only keep it.
        if (tiles.length === 0 && (onRow ? k === "down" : k === "ok" || k === "left" || k === "right")) {
          swallow(e);
          if (k !== "ok") wake(true); else if (!e.repeat) { if (paused) playPause(); else hide(); }
          return;
        }
        if (onRow && k === "down") { swallow(e); setToolsOpen(true); setTimeout(() => focusFirst(document, firstTile), 16); wake(true); return; }
        if (onRow && k === "up") { swallow(e); if (canWind) { keptKey = { id: "tp-pause", at: Date.now(), of: channel.id }; show("seek"); } else wake(true); return; }
        if (!onRow && k === "up" && rowCards.length > 0) { swallow(e); setToolsOpen(false); setTimeout(() => focusFirst(document, rowCards[0]?.id), 16); wake(true); return; }
        if (k === "left" || k === "right") {
          swallow(e);
          const to = Math.max(0, Math.min(ids.length - 1, (at < 0 ? 0 : at) + (k === "left" ? -1 : 1))); // the ends are walls
          focusFirst(document, ids[to]);
          wake(true);
          return;
        }
        if (k === "up") { swallow(e); if (canWind) { keptKey = { id: "tp-pause", at: Date.now(), of: channel.id }; show("seek"); } else show("info"); return; }
        if (k === "ok") { swallow(e); if (!e.repeat) okDownOn.current = at >= 0 ? (ids[at] as string) : null; wake(true); return; }
        swallow(e);
        wake(true);
        return;
      }
      swallow(e);
      // 2.5.8 (Android PlayerHud): OK on the info hides it again, as on a TV's own player; paused, OK carries on.
      // On the timeline OK still pauses and carries on, as a film's seek bar does.
      if (k === "ok" && step === "info") { if (!e.repeat) { if (paused) playPause(); else show("tiles"); } return; }
      if (step === "seek") {
        // ◀ ▶ walk the transport's keys, OK presses the one in focus; held, ◀◀ ▶▶ wind faster (2.6.0).
        const keys = [...keysMid, ...keysEnd];
        const ids = keys.map((x) => x.id);
        const focused = (document.activeElement as HTMLElement | null)?.dataset.focus ?? "";
        // On the bar: ◀ ▶ move along it (held, faster), OK pauses and plays, ▼ the keys, ▲ the info.
        if (focused === "tp-bar" || !ids.includes(focused)) {
          if (k === "left" || k === "right") { scrub(k === "left", rep); return; }
          if (k === "ok") { if (!e.repeat) playPause(); wake(true); return; }
          if (k === "down") { focusFirst(document, "tp-pause"); wake(true); return; }
          if (k === "up") { show("info"); return; }
          wake(true);
          return;
        }
        if (k === "up") { focusFirst(document, "tp-bar"); wake(true); return; }
        const at = Math.max(0, ids.indexOf(focused));
        if (k === "left" || k === "right") {
          const to = Math.max(0, Math.min(ids.length - 1, at + (k === "left" ? -1 : 1)));
          focusFirst(document, ids[to]);
          wake(true);
          return;
        }
        if (k === "ok") {
          const key = keys[at];
          if (key && (!e.repeat || key.id === "tp-back" || key.id === "tp-fwd")) { keptKey = { id: key.id, at: Date.now(), of: channel.id }; key.run(rep); }
          return;
        }
        if (k === "down") { show("tiles"); return; }
        wake(true);
        return;
      }
      if (k === "ok") { if (!e.repeat) playPause(); wake(); return; }
      // The info step.
      if (k === "down") { show(canWind ? "seek" : "tiles"); return; }
      if (k === "up") { hide(); return; }
      if (k === "left" || k === "right") { openPanel(k === "left" ? "channels" : "history"); return; }
      wake();
    };
    // OK on a tile acts on its release, and only for a press that also went down there (TvBoxLiveHud.kt:55-74).
    const onKeyUp = (e: KeyboardEvent) => {
      const upKey = remoteKey(e);
      if (upKey === "lastChannel" && lastKeyDown.current) { lastKeyDown.current = false; e.stopPropagation(); e.preventDefault(); goPrevious(); return; }
      if (upKey === "ok" && okJobHeld.current) {
        okJobHeld.current = false;
        e.stopPropagation(); e.preventDefault();
        const h = hud.current;
        if (!suspended && !sheet && !dialog && h.panel === null && state !== "failed" && digits === "" && liveKeyFree(h.shown, h.step, "ok")) runLiveJob(liveKeyJob(settings.liveKeys, "ok"), true, 0);
        return;
      }
      if (upKey !== "ok" || okDownOn.current === null) return;
      const id = okDownOn.current;
      okDownOn.current = null;
      const el = document.activeElement as HTMLElement | null;
      const tile = tiles.find((x) => x.id === id) ?? rowCards.find((x) => x.id === id);
      if (el?.dataset.focus === id && tile) { e.preventDefault(); if (id.startsWith("tr-")) tile.run(); else runTile(tile as TileDef); }
    };
    const onMove = (e: MouseEvent) => { if (!inert && (e.movementX !== 0 || e.movementY !== 0) && state !== "failed") {
      if (desktop() && !mouse.current.moved() && !shown) return; // a click put the buttons away: a shaking hand does not bring them
      if (!shown || desktop() && hud.current.passive) { if (desktop()) show("tiles"); else show(); } else wake(); } };
    document.addEventListener("keydown", onKey, true);
    document.addEventListener("keyup", onKeyUp, true);
    document.addEventListener("mousemove", onMove, true);
    return () => {
      document.removeEventListener("keydown", onKey, true);
      document.removeEventListener("keyup", onKeyUp, true);
      document.removeEventListener("mousemove", onMove, true);
    };
  });

  // The error screen comes with the focus on Retry (150 ms after it opens).
  useEffect(() => { if (state === "failed" && !inert) { const id = setTimeout(() => focusFirst(document, "pl-retry"), 150); return () => clearTimeout(id); } return undefined; }, [state, inert]);

  // The first picture fades in from black (250 ms after it plays, over 320 ms), only when the player opens.
  const [revealed, setRevealed] = useState(came);
  const [coverGone, setCoverGone] = useState(came);
  useEffect(() => { if (state === "playing") setRevealed(true); }, [state]);
  useEffect(() => { if (!revealed) return; const id = setTimeout(() => setCoverGone(true), 650); return () => clearTimeout(id); }, [revealed]);
  // Opening: "reconnecting" under the spinner after 10 s of a stall of a stream that had played.
  const [stalled, setStalled] = useState(false);
  const played = useRef(false);
  useEffect(() => {
    setStalled(false);
    if (state === "playing") { played.current = true; return; }
    if (state !== "loading" || !played.current) return;
    const id = setTimeout(() => setStalled(true), RECONNECT_NOTICE_MS);
    return () => clearTimeout(id);
  }, [state]);
  useEffect(() => { played.current = false; }, [channel.id]);

  // The picture in the docked corner is always fitted (no scale spilling over the panel); full screen has the zoom.
  const look = useZoomStyle(video, dock ? "fit" : aspect, !dock);
  const videoStyle = dock
    ? { ...look, left: `${dock.x}px`, top: `${dock.y}px`, width: `${dock.w}px`, height: `${dock.h}px` }
    : look;
  // A picture that came over is not the page's own element: it is given the same look, and who follows its place is told.
  useLayoutEffect(() => { const el = video.current, mine = own.current; if (el && mine && el !== mine) dress(el, mine); });
  useLayoutEffect(() => { pictureMoved(); }, [dock?.x, dock?.y, dock?.w, dock?.h]);
  const chips = [resolutionChip(video.current?.videoHeight ?? 0), engine && settings.showEngine ? engineLabel(engine) : null].filter((x): x is string => !!x);
  const place = useMemo(() => (ownNumbers ? index : catalog.findIndex((c) => c.id === channel.id)), [ownNumbers, index, catalog, channel.id]);
  const number = ui.numbers ? String((place >= 0 ? place : index) + 1) : null;
  const failed = state === "failed";

  // ---- TV-box info (TvBoxPlayerInfo.kt) ----
  const cur = at.now;
  // A film or a series on air: its poster in the logo's place and what it is about under the times (TMDB, 2.5.3).
  const artSettings = useMemo<ArtSettings>(() => ({
    metadataOn: settings.metadataOn, tmdbKey: settings.tmdbKey, tmdbLanguage: settings.tmdbLanguage, programmePosters: settings.programmePosters,
  }), [settings.metadataOn, settings.tmdbKey, settings.tmdbLanguage, settings.programmePosters]);
  const art = useProgrammeArt(cur && watching < cur.stop ? cur.title : null, artSettings);
  const cardArt = useMemo<ArtSettings>(() => ({ ...artSettings, programmePosters: settings.recentPictures }), [artSettings, settings.recentPictures]);
  const about = art ? aboutText(art) : "";
  // The poster stands from the title to the last line, whatever the text size: its width follows the text's height (2:3).
  const textBox = useRef<HTMLDivElement>(null);
  const [artW, setArtW] = useState(120);
  // Measured when a line of it comes or goes, not at every draw: reading a height makes the TV lay the page out at once.
  useEffect(() => {
    const h = art ? textBox.current?.offsetHeight ?? 0 : 0;
    if (h > 0) setArtW((w) => { const next = Math.round(h / 1.5); return Math.abs(next - w) > 1 ? next : w; });
  }, [art, about, !!at.next, !!cur, shown, step, settings.infoStory, settings.infoText]);
  // What the stream is (2.5.3/2.5.4): on the right of the line of what follows, refreshed every two seconds while shown.
  // They are drawn by LiveFacts alone: here only whether there are any.
  const facts = useStreamFacts(video, engineFacts, shown && !inert && state === "playing", `${channel.id}|${archive?.url ?? ""}`);
  const filmPos = film !== null ? (filmRun ? filmRun.to : drag !== null ? drag * film : Math.min(film, video.current?.currentTime ?? 0)) : 0;
  const filmTime = film !== null ? `${hms(filmPos * 1000)} / ${hms(film * 1000)}` : null;
  const progress = film !== null ? filmPos / film : cur ? Math.max(0, Math.min(1, (watching - cur.start) / Math.max(1, cur.stop - cur.start))) : 1;
  // The bar is the programme being watched. A rewind past its edge shows a few hours: a mark where each programme starts, and
  // over the dot, while it moves, the programme it is on with its poster (the one already looked up for the info).
  const reachMs = Math.max(0, (channel.catchupDays ?? 0) * 86_400_000);
  const windowed = step === "seek" && canScrub && programmes.length > 0;
  const span = windowed && (!cur || (!!run && leftProgramme(programmes, run.base, watching))) ? seekSpan(watching, tick, reachMs) : null;
  const spanKey = span ? Math.round(span.from / 30_000) : 0;
  const marks = useMemo(() => (span ? programmeMarks(programmes, span.from, span.to) : []), [programmes, spanKey, !!span]);
  spanRef.current = span;
  const bar = { dot: span ? fracIn(watching, span.from, span.to) : progress, marks };
  const moving = !!run && Date.now() - runAt.current <= SEEK_RUN_SHOW_MS + 100;
  const counter = filmRun ? t("tbSeekCounter", { d: signed(Math.round(filmRun.to - filmRun.from)), t: hms(filmRun.to * 1000) }) : moving && run ? t("tbSeekCounter", { d: signed(Math.round(run.moved)), t: clockSec(watching) }) : null;
  const peek = moving && counter && windowed && cur
    ? { title: cur.title, range: t("tbRange", { a: clock(cur.start), b: clock(cur.stop) }), counter, posterUrl: settings.seekPosters ? art?.posterUrl ?? null : null }
    : null;
  const transportKey = (x: (typeof transport)[number]) => (
    <button key={x.id} class={`tp-key${x.active ? " active" : ""}${x.id === "tp-live" ? " live" : ""}${x.id === "tp-start" ? " named" : ""}`} data-focus={x.id} aria-label={x.label}
      onClick={(ev) => { if ((ev as MouseEvent).detail > 0) { keptKey = { id: x.id, at: Date.now(), of: channel.id }; x.run(0); } }}>
      {x.id === "tp-live" ? <><i class="tp-dot" />{x.label}</> : x.id === "tp-rec" ? <Icon name="record" size={30} /> : <TransportIcon name={x.icon} />}
      {x.id === "tp-start" ? <span class="tp-key-name">{x.label}</span> : null}
    </button>
  );
  // Settings › stream details (#4275): off, neither the figures nor the quality marks stand beside the channel.
  const streamFacts = settings.infoStream && facts.known;
  const qualityChips = !settings.infoStream ? [] : chips.filter((c) => !streamFacts || c !== resolutionChip(video.current?.videoHeight ?? 0)).slice(0, 4);
  const tags = streamFacts || qualityChips.length > 0 ? <LiveFacts feed={facts.feed} more={qualityChips} /> : null;
  const clockAt = infoClockPlace(settings);
  const info = (
    <>
      {clockAt === 2 ? <StreamCorner place={2} /> : null}
      <div class={`tb-row${art ? " art" : ""}`}>
        {/* The logo gives way to the poster in a short fade (2.5.4); the poster's own picture fades in as it loads. */}
        {art
          ? <div class="tb-art" key={art.posterUrl}><ProgrammePoster url={art.posterUrl} width={artW} /></div>
          : <div class="tb-logo" key="logo"><ChannelLogo channel={channel} /></div>}
        <div class="tb-text" ref={textBox}>
          {/* A line too long for the screen runs sideways while the info is up (the channel list's marquee), on a phone. */}
          {/* The channel comes first, as on any television (Android 22614c08): which channel this is reads before what is on it. */}
          {compactLayout()
            ? <Marquee class="tb-title" text={number ? `${number} ${channel.name}` : channel.name} on={shown} />
            : (
              // The quality marks sit beside the channel, so the programme lines below take the whole width (#3227).
              // The small logo after the number only while a poster stands in the big logo's place.
              <div class="tb-head">
                <div class="tb-title">{settings.infoShowFirst && cur ? cur.title : <>{number ? <span class="tb-num">{number}</span> : null}{art ? <InfoChannelMark channel={channel} /> : null}{channel.name}</>}</div>
                {tags}
              </div>
            )}
          <div class="tb-line">
            {cur ? <span>{t("tbRange", { a: clock(cur.start), b: clock(cur.stop) })}</span> : null}
            {cur ? <span class="tb-mini"><i style={{ width: `${Math.round(progress * 100)}%` }} /></span> : null}
            {cur ? <span>{t("tbMinutes", { n: Math.max(0, Math.floor((cur.stop - watching) / 60_000)) })}</span> : null}
            {filmTime ? <span>{filmTime}</span> : null}
            {/* The programme on air takes the channel's old place, after the times and the bar. */}
            <span class="tb-ch"><Marquee class="tb-ch-name" text={settings.infoShowFirst && cur && !compactLayout() ? (number ? `${number} ${channel.name}` : channel.name) : cur ? cur.title : t("tbNoGuide")} on={shown} /></span>
            {p.playlistName ? <span class="tb-pl">{p.playlistName}</span> : null}
            {/* With nothing to follow there is no next line: the tags sit level with the channel (2.5.9). */}
          </div>
          {/* The story in one line that runs sideways, again and again, while the info is up (the channel list's marquee). */}
          {about && settings.infoStory ? <Marquee class="tb-about" text={about} on={shown} /> : null}
          {/* What follows on the left; on its right, level with it, what the stream is (2.5.4 nextLine). */}
          {at.next ? (
            <div class="tb-line tb-next">
              {at.next ? <span>{t("tbRange", { a: clock(at.next.start), b: clock(at.next.stop) })}</span> : null}
              {compactLayout() ? <Marquee class="tb-next-title" text={at.next ? at.next.title : ""} on={shown} /> : <span class="tb-next-title">{at.next ? at.next.title : ""}</span>}
            </div>
          ) : null}
        </div>
        {/* Phone and narrow window: all of the stream's tags together, under the text or on its right (on a TV they are beside the channel). */}
        {compactLayout() && tags ? <div class="tb-side">{tags}</div> : null}
      </div>
      <SeekTimeline
        dot={drag ?? bar.dot} marks={bar.marks} seeking={step === "seek"} behind={offsetSec > 1 || (!!run && run.moved < 0)}
        touchable={film !== null || (canScrub && !!cur)} dragging={drag !== null} peek={peek} counter={peek ? null : counter}
        onPointerDown={(e) => barDown(e, cur)} onPointerMove={(e) => barMove(e)} onPointerUp={(e) => barUp(e, cur)} onPointerCancel={() => setDrag(null)} />
      {step === "seek" ? (
        // The programme's time on the left, the transport in the middle, "С начала" and ЭФИР on the right (Android).
        <div class="tp-row tp-row3" role="toolbar">
          <span class="tpk-side">{filmTime ? <span class="tp-time">{filmTime}</span> : cur ? <span class="tp-time">{t("tbRange", { a: clock(cur.start), b: clock(cur.stop) })}</span> : null}</span>
          <span class="tpk-mid">{keysMid.map(transportKey)}</span>
          <span class="tpk-side end">{keysEnd.map(transportKey)}</span>
        </div>
      ) : null}
    </>
  );

  /** The circle: at once, or with it switched off only when the channel takes long to open. */
  const opensLong = useLongLoading(state === "loading", target.url, settings.zapSpinner);
  /** What is on air now: the sleep timer can wait for its end. */
  const liveNow = guide.data.nowNext(channel.id, tick).now;

  // A mouse or an air remote's pointer (af69acf): a click on the left edge opens the channel list as ◀ does, on the
  // right edge the recently watched as ▶, anywhere else shows or hides the info. Controls on screen take their own clicks.
  const onPointer = (e: MouseEvent) => {
    if (inert || panel !== null) return;
    const target = e.target as HTMLElement | null;
    if (target?.closest("button, a, input, .tp, .tb-tiles, .tb-time.touchable, .tb-side, [data-modal]")) return;
    const box = (e.currentTarget as HTMLElement).getBoundingClientRect();
    const x = e.clientX - box.left;
    const edge = box.width * POINTER_EDGE;
    if (!failed && x < edge) { hide(); openPanel("channels"); return; }
    if (!failed && x > box.width - edge && p.recents.length > 0) { hide(); openPanel("history"); return; }
    if (failed) return;
    // A phone has no remote to step down to the tiles: a touch brings the info and the tiles together.
    // On a phone the info that came up by itself (a new channel) turns into the controls instead of going away.
    if (compactLayout()) { if (hud.current.shown && hud.current.step === "tiles") hide(); else show("tiles"); return; }
    // A mouse has no ▼ to step down with: the buttons come at once.
    mouse.current.clicked(hud.current.shown);
    if (hud.current.shown) hide(); else show(desktop() ? "tiles" : "info");
  };

  return (
    <div class={`player pv${came ? " over" : ""}`} onClick={onPointer}>
      <video poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7" ref={video} class="video pv-video" style={videoStyle} autoplay playsInline />
      {coverGone ? null : <div class={`pv-cover${revealed ? " off" : ""}`} />}

      <Loading on={(opensLong || (state === "loading" && stalled)) && panel === null} stalled={stalled} />
      {/* Settings › player clock: over the whole picture only, never beside the panel (OwnTVShell.kt:1950-1954). */}
      {settings.playerClock && !dock && panel === null ? (
        <CornerClock size={settings.clockSize} weight={settings.clockWeight} bg={settings.clockBg} color={settings.clockColor} alpha={settings.clockAlpha} corner={settings.clockCorner} />
      ) : null}
      {recording ? <RecBadge /> : null}

      {/* Top-start: the digits being typed, or what they found. */}
      {digits !== "" || tuneNote ? (
        <div class="pv-osd">
          {tuneNote && "channel" in tuneNote ? (
            <div class="pv-tuned">
              <div class="pv-tuned-logo"><ChannelLogo channel={tuneNote.channel} /></div>
              <div class="pv-tuned-text">
                <div class="pv-tuned-name">{tuneNote.channel.name}</div>
                <div class="pv-tuned-sub">{t("tbChannelNumber", { n: tuneNote.n })}</div>
              </div>
            </div>
          ) : (
            <div class="pv-card" key={digits}>
              <div class="pv-card-label">{t("tbChannelLabel")}</div>
              <div class="pv-card-digits">{digits || (tuneNote && "digits" in tuneNote ? tuneNote.digits : "")}{digits ? <span class="pv-caret" /> : null}</div>
              {tuneNote && "error" in tuneNote ? <div class="pv-card-error">{tuneNote.error}</div> : null}
              {digits ? <div class="pv-card-bar"><i /></div> : null}
            </div>
          )}
        </div>
      ) : null}

      <Presence show={shown && !failed && !inert}>
        {(out) => (
          <div class={`tb-hud${out ? " out" : ""}${step === "tiles" ? " tiles" : ""}`}>
            <div class="tb-shade" />
            {/* Top right, as on other TV players: the clock and the date (TvBoxStreamCorner.kt). */}
            {/* Phone: a top shutter with the way back and the clock (on a TV the corner stands alone; the button is hidden). */}
            {/* Phone: pause and play in the middle of the picture, with the shutters (hidden on a TV, where OK does it). */}
            {state === "loading" ? null : <button class="tb-play" aria-label={paused ? t("tbPlay") : t("playerPause")} onClick={(ev) => { ev.stopPropagation(); playPause(); wake(true); }}>
              <Icon name={paused ? "play" : "pause"} size={34} />
            </button>}
            <div class="tb-top">
              <button class="tb-back" aria-label={t("wzBack")} onClick={(ev) => { ev.stopPropagation(); hide(); p.onExit(); }}><Icon name="back" size={24} /></button>
              {/* Left top is also where a number typed in shows its channel: the clock waits. */}
              {clockAt === 0 || (clockAt === 1 && digits === "" && !tuneNote) ? <StreamCorner place={clockAt} /> : null}
            </div>
            <div class="tb-col" data-text={String(Math.min(3, Math.max(0, settings.infoText | 0)))}>
              {info}
              {step === "tiles" && rowCards.length > 0 ? <RecentRow cards={rowCards} now={tick} art={cardArt} /> : null}
              {step === "tiles" && tiles.length > 0 && (toolsOpen || rowCards.length === 0 || compactLayout() || desktop() !== null) ? (
                <div class="tb-tiles" role="toolbar">
                  {tiles.map((x) => (
                    <button key={x.id} class={`tb-tile${x.active ? " active" : ""}`} data-focus={x.id} aria-pressed={x.active} onClick={(ev) => { if ((ev as MouseEvent).detail > 0) runTile(x); }}>
                      <span class="tb-disc">{x.glyph ? <TrackGlyph kind={x.glyph} size={32} /> : <Icon name={x.icon} size={32} />}</span>
                      <span class="tb-tile-label">{x.label}</span>
                    </button>
                  ))}
                </div>
              ) : null}
            </div>
          </div>
        )}
      </Presence>
      {/* After the controls: they hide it, a paused button of theirs says the same (player.css). */}
      {paused && !failed && !inert ? <PauseMark /> : null}

      {failed ? <PlayerError quiet={panel !== null} frame={dock} onRetry={retry} retryId="pl-retry" reason={reason} /> : null}

      <Presence show={panel !== null}>
        {(out) => (
          <PlayerPanel
            kind={panel ?? "channels"} archive={panelArchive} everything={panelAll} closing={out} columns={settings.threeColumns} wrap={settings.listWrap}
            channels={channels} catalog={catalog} playing={channel} at={archive ? watching : null} recents={p.recents} favorites={p.favorites} onFav={p.onFav} interests={settings.interests}
            preview={settings.preview} dwell={settings.panelDwell} recentPreview={settings.recentPreview} loading={opensLong}
            onPick={(c, list) => { startOfPanel.current = null; hud.current.panel = null; setPanel(null); if (c.id !== channel.id) p.onPick(c, list); }}
            onLive={archive ? () => { startOfPanel.current = null; hud.current.panel = null; setPanel(null); p.onLive(); } : undefined}
            onPreview={(c, list) => { if (!startOfPanel.current) startOfPanel.current = { c: channel, list: channels, at: momentNow() }; p.onPick(c, list); }}
            onDismiss={(byBack) => { const out = listBackLeaves(byBack === true, backOpened.current, startOfPanel.current?.c.id ?? null, channel.id); closePanel(); if (out) p.onExit(); }}
            onUpcoming={p.onUpcoming}
            onGo={(to) => { hud.current.panel = null; setPanel(null); p.onGo(to); }}
            onSettings={() => { startOfPanel.current = null; hud.current.panel = null; setPanel(null); p.onOpenSettings?.(); }}
            onDock={setDock} settings={settings} onLook={(s) => p.onChangeSettings?.(s)}
            // The same list in another order: CH+ and CH- go as it reads now.
            onOrder={(list) => { if (!archive) p.onPick(channel, list); }}
            art={artSettings}
            // The channel's archive under the picture (2.5.3): OK on an aired programme plays it, the panel closes.
            onArchive={(c, prog, list) => { startOfPanel.current = null; hud.current.panel = null; setPanel(null); p.onArchiveOf?.(c, prog, list); }}
          />
        )}
      </Presence>

      {dialog === "aspect" ? (
        <AspectDialog value={aspect} onClose={() => setDialog(null)} onPick={(a) => { setDialog(null); pickZoom(a); }} />
      ) : null}
      {dialog === "audio" || dialog === "subs" ? (
        <TrackDialog kind={dialog === "audio" ? "audio" : "subtitle"} tracks={dialog === "audio" ? audioList : subList} onClose={() => setDialog(null)}
          onPick={(x) => {
            setDialog(null);
            if (dialog !== "audio") {
              selectSubtitle(x);
              if (!hlsSubs) return;
              rememberPlayer(itemKey, "hls");
              setPendingSub({ track: x }); setEngineOverride("hls"); // the TV's decoder cannot switch them: hls.js can
              return;
            }
            if (!x) return;
            if (engine === "avplay") rememberPlayer(itemKey, "avplay");
            if (tracks.audio.length > 1) { selectAudio(x); return; }
            // The TV's decoder cannot switch: hls.js can. It opens on this track, now and the next time.
            itemPrefs.rememberAudio(itemKey, x.lang, x.label, renditions.indexOf(x), renditions.length);
            rememberPlayer(itemKey, "hls");
            setEngineOverride("hls");
          }} />
      ) : null}
      {dialog === "about" ? <AboutProgramme channel={channel} at={watching} cur={at.now} next={at.next} story={about} onClose={() => setDialog(null)} /> : null}
      {dialog === "sleep" ? (
        <SleepDialog
          leftMs={sleepAt !== null ? sleepAt - Date.now() : null}
          endLabel={!archive && liveNow ? t("tbSleepEndProgramme") : null}
          onClose={() => setDialog(null)}
          onPick={(m) => {
            setDialog(null);
            setSleepAt(m === null ? null : m === "end" ? (liveNow?.stop ?? null) : Date.now() + m * 60_000);
          }}
        />
      ) : null}
    </div>
  );
}

/** The recently watched row under the info (2.6.0 TvBoxRecentRow): matte cards in the logo's colour, what is on. */
function RecentRow({ cards, now, art }: { cards: RowCard[]; now: number; art: ArtSettings }) {
  return (
    <div class="tr-wrap">
      <div class="tr-title">{t("tbRecent")}</div>
      <div class="tr-row" role="toolbar">
        {cards.map((c) => <RecentCard key={c.id} card={c} now={now} art={art} />)}
      </div>
    </div>
  );
}

function RecentCard({ card, now, art }: { card: RowCard; now: number; art: ArtSettings }) {
  const guide = useContext(GuideContext);
  const ch = card.channel;
  const tint = useLogoTint(ch ? logoOf(ch, guide.data, guide.logos) : undefined);
  const on = ch ? guide.data.nowNext(ch.id, now).now : null;
  const picture = useProgrammeStill(on ? on.title : null, art);
  const done = on ? Math.max(0, Math.min(1, (now - on.start) / Math.max(1, on.stop - on.start))) : 0;
  return (
    <button class={`tr-card${ch ? "" : " lead"}${picture ? " pic" : ""}`} data-focus={card.id} style={tint ? { background: tint } : undefined}
      onClick={(ev) => { if ((ev as MouseEvent).detail > 0) card.run(); }}>
      {picture ? <img class="tr-pic" src={picture} alt="" decoding="async" /> : null}
      {ch ? <span class="tr-logo"><ChannelLogo channel={ch} /></span> : <Icon name={card.icon ?? "list"} size={40} />}
      <span class="tr-name">{on ? on.title : card.label}</span>
      {on ? <span class="tr-bar"><i style={{ width: `${(done * 100).toFixed(1)}%` }} /></span> : null}
    </button>
  );
}

/**
 * The whole description of what is on (#683, #695): the title in full, its time and what is left, the description and
 * what follows. Opened by a remote key given that job, or by OK on the info; OK or Back close it.
 */
function AboutProgramme({ channel, at, cur, next, story, onClose }: {
  channel: Channel; at: number; cur: Programme | null; next: Programme | null;
  /** What the film is about (TMDB), for a guide that tells nothing: the info had it, this window did not (#4873). */
  story: string; onClose: () => void;
}) {
  const guide = useContext(GuideContext);
  const [desc, setDesc] = useState<string | undefined>(cur?.desc);
  useEffect(() => {
    let live = true;
    if (cur) guide.data.describeWhole(channel.id, cur).then((d) => { if (live) setDesc(d); });
    return () => { live = false; };
  }, [cur?.start, channel.id]);
  useEffect(() => { const id = setTimeout(() => focusFirst(document, "about-close"), 16); return () => clearTimeout(id); }, []);
  // A text longer than the card runs under ▲ ▼ (large text, a small window); the focus stays on the close button.
  const text = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const k = remoteKey(e), el = text.current;
      if (!el || (k !== "up" && k !== "down") || el.scrollHeight <= el.clientHeight + 1) return;
      e.stopPropagation(); e.preventDefault();
      el.scrollTop += (k === "down" ? 1 : -1) * Math.round(el.clientHeight * 0.6);
    };
    document.addEventListener("keydown", onKey, true);
    return () => document.removeEventListener("keydown", onKey, true);
  }, []);
  const left = cur ? Math.max(0, Math.round((cur.stop - at) / 60_000)) : 0;
  return (
    <div class="pv-about" data-modal role="dialog" aria-label={cur?.title ?? channel.name}>
      <div class="pv-about-card">
        <div class="pv-about-ch"><span class="pv-about-logo"><ChannelLogo channel={channel} /></span><span class="pv-about-name">{channel.name}</span></div>
        <div class="pv-about-title">{cur ? cur.title : t("tbNoGuide")}</div>
        {cur ? <div class="pv-about-time">{t("tbRange", { a: clock(cur.start), b: clock(cur.stop) })} · {t("tbMinutes", { n: left })}</div> : null}
        {desc || story ? <div class="pv-about-desc" ref={text}>{desc || story}</div> : null}
        {next ? <div class="pv-about-next">{t("tbRange", { a: clock(next.start), b: clock(next.stop) })} {next.title}</div> : null}
        <button class="st-focusable pv-about-close" data-focus="about-close" onClick={onClose}><Icon name="close" size={22} /></button>
      </div>
    </div>
  );
}
