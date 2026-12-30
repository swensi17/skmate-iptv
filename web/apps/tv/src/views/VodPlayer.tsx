import { useEffect, useMemo, useRef, useState } from "preact/hooks";
import { NEXT_EPISODE_AT_END_MS, NEXT_EPISODE_CARD_MS, type Channel, type Episode, type Movie, type Show } from "@skmate/core";
import { Button, focusFirst, isBack, Presence } from "@skmate/ui";
import { t } from "../i18n";
import { canExit, exitApp, remoteKey } from "../platform";
import type { Settings } from "../state/settings";
import { defaultZoom, itemPrefs, showAudioTile, showSubtitleTile, type ZoomMode } from "@skmate/player";
import { refuseSpeed, setVodSpeed, SPEED_LOOK_MS, speedHolds, speedOffered, vodSpeed } from "../state/speed";
import { setVodSleep, sleepFor, sleepLeft, vodSleep, type VodSleep } from "../state/sleep";
import { playerFor, rememberPlayer, useSoundAsk } from "../state/soundPlayer";
import { usePlayback } from "../state/usePlayback";
import { useSite } from "../state/useSite";
import { offlineNow } from "../platform/oldTv";
import { clipOf, isClip, remindRutube } from "../state/kino";
import { hallId, useSeen } from "../state/kinoSeen";
import { SKIP, skipPress, WATCH } from "../state/skipKeys";
import { mayGo, SKIP_WAIT_S, skipAt, useSkips } from "../state/skips";
import { SiteFrame } from "./SiteFrame";
import {
  AspectDialog, compactLayout, CornerClock, infoClockPlace, hms, Loading, PlayerError, SleepDialog, TrackDialog, useZoomStyle,
} from "./PlayerChrome";
import { FilmHud, type FilmTile } from "./FilmHud";
import { TransportIcon } from "./TransportIcon";
import { pcWords } from "../i18n/pcWords";
import { VodDetails } from "./VodDetails";
import { kinoWords } from "./kinoWords";
import { FilmWait, useCome, useFilmLogo } from "./FilmWait";
import type { VodSource } from "../state/library";
import { EpisodesDialog, SkipDialog, SpeedDialog, speedText } from "./FilmWindows";
import "./player.css";

/** 1:05:09 or 5:09. */
export function clockOf(ms: number): string {
  return hms(ms);
}

/** The key of the row over the tiles that stands nearest to [tile]. */
function nearestKey(tile: HTMLElement): HTMLElement | null {
  const mid = (el: HTMLElement) => { const r = el.getBoundingClientRect(); return r.left + r.width / 2; };
  const at = mid(tile);
  return Array.from(document.querySelectorAll<HTMLElement>(".vod-player .tp-row [data-focus]")).sort((a, b) => Math.abs(mid(a) - at) - Math.abs(mid(b) - at))[0] ?? null;
}

const SAVE_EVERY_MS = 10_000;
/** The mark of winding stays this long after the last press. */
const WOUND_MS = 900;

interface Props {
  title: string;
  subtitle?: string;
  url: string;
  headers?: Record<string, string>;
  /** Where to begin, in ms (a resumed film). */
  startMs: number;
  settings: Settings;
  /** The place reached: every 10 s, on pause and on leaving (Android's MovieViewModel). */
  onProgress: (positionMs: number, durationMs: number) => void;
  onExit: () => void;
  /** The episode after this one: its card shows 30 s before it starts, 8 s before the end (PlayerHud). */
  next?: { label: string; pic?: string | undefined; /** What it is to this one: said on the card. */ as?: "episode" | "part" | "show" | "list" | undefined; play: () => void } | null;
  /** The episode before this one: the media Previous key plays it (PlaybackSession onSkipToPrevious); none = the key does nothing. */
  prev?: { label: string; play: () => void } | null;
  /** The film, or the whole series, whose zoom and audio / subtitle choice are remembered (Android trackKey). */
  trackKey?: string;
  /** What plays, for its description. */
  item?: Movie | Show;
  kind?: "movie" | "series";
  /** The episodes of the series and the way to another of them (the window of the Episodes button). */
  series?: { episodes: readonly Episode[]; current: string; places: () => (id: string) => { positionMs: number; durationMs: number } | undefined; play: (e: Episode) => void } | null;
  /** The library: what is opened from the film's page leaves the player for that film's own. */
  library?: { source: VodSource; onOpen: (item: Movie | Show, kind: "movie" | "series") => void } | undefined;
  favorite?: boolean;
  onFavorite?: () => void;
  onOpenSettings?: () => void;
  /** The choice of what to skip, the same as in the settings. */
  onSkipParts?: (v: Settings["skipParts"]) => void;
  /** A trailer: its film's page stands under the player already. */
  trailer?: boolean;
  /** Something else to play instead of what did not open; without it the error is shown. */
  onFailed?: (() => void) | undefined;
  /** Its picture came: cut off later, it says so and gives way to no other. */
  onBegun?: (() => void) | undefined;
  /** A reminder or the settings are over the film: the keys are theirs. */
  suspended?: boolean;
}

/** Seconds from the end of a channel's video to the next one. */
const WAIT_NEXT_S = 5;

/**
 * A film or an episode full screen, with the channels' own controls (FilmHud). Hidden: ◀ ▶ wind by the seek step with
 * only a mark at that side of the picture, any other key shows them with Play focused. Shown: the arrows walk the buttons, ◀ ▶ on the
 * timeline wind, Back hides them; Back again leaves. The place is kept, and a restarted stream (a stall) goes back to it.
 */
export function VodPlayer(p: Props) {
  const video = useRef<HTMLVideoElement>(null);
  const target = useMemo<Channel>(() => ({ id: p.url, name: p.title, url: p.url, group: "", ...(p.headers ? { headers: p.headers } : {}) }), [p.url]);
  const itemKey = p.trackKey ?? p.url;
  /** Samsung's own player, for a sound track the page's decoder does not tell of. */
  const [soundOn, setSoundOn] = useState(() => playerFor(itemKey));
  /** A film of YouTube, Rutube or Vimeo: the site's player under these controls. The screen is a new one for every address, so the choice stands. */
  const clip = clipOf(p.url);
  useMemo(() => remindRutube(p.item), [p.url]);
  const { state, engine, paused, retry, togglePause, tracks, selectAudio, selectSubtitle, reason, site } = clip ? useSite(video, clip) : { site: null, ...usePlayback(video, target, {
    // Settings › films and archive buffer: seconds ahead, 0 = Auto (hls.js' own amount).
    userAgent: p.settings.userAgent, engine: soundOn ?? p.settings.engine, bufferSeconds: p.settings.vodBuffer, openTimeoutMs: p.settings.openTimeout * 1000, autoRestart: p.settings.autoRestart,
    log: p.settings.playbackLog, trackKey: itemKey, explain: true, nameTracks: true,
  }) };
  useEffect(() => { if (state === "playing") { setBegun(true); p.onBegun?.(); } if (state === "failed") p.onFailed?.(); }, [state]);
  useSeen(video, hallId(p.item, p.trailer), state === "playing" && !site?.ad);
  const [pos, setPos] = useState(p.startMs);
  const [dur, setDur] = useState(0);
  const [shown, setShown] = useState(true);
  const [dismissed, setDismissed] = useState(false);
  // Zoom: the default unless one was picked for this film or series (OwnTVPlayer setZoomModeByUser).
  const [aspect, setAspect] = useState<ZoomMode>(() => itemPrefs.get(itemKey)?.zoom ?? defaultZoom(p.settings.zoomMode, p.settings.aspect));
  const pickZoom = (z: ZoomMode) => { setAspect(z); itemPrefs.rememberZoom(itemKey, z); };
  /** Until the first picture the film's own name stands over its still; later waits are a small circle. */
  const mark = useFilmLogo(p.item, p.kind, p.settings);
  const [begun, setBegun] = useState(false);
  const come = useCome(video);
  const [dialog, setDialog] = useState<"aspect" | "sleep" | "audio" | "subs" | "episodes" | "speed" | "skips" | "about" | null>(null);
  const askSound = useSoundAsk({ of: p.url, state, engine, tracks: tracks.audio, toAvplay: () => setSoundOn("avplay"), open: () => setDialog("audio") });
  const [sleep, setSleepState] = useState<VodSleep>(vodSleep);
  const setSleep = (v: VodSleep) => { setVodSleep(v); setSleepState(v); };
  // Settings › autoplay next episode (OwnTVPlayer advanceAfterNaturalEnd): off, an episode ends where it ends. So it does
  // when the sleep timer waits for the end.
  const autoNext = p.settings.autoPlayNext && !!p.next && sleep !== "end";
  /** A channel's video: at its end the next one stands over the picture and begins by itself after [WAIT_NEXT_S]. */
  const inList = !p.trailer && !!p.item && isClip(p.item) && !!(p.next || p.prev);
  const [upNext, setUpNext] = useState<number | null>(null);
  const last = useRef(p.startMs);
  const hide = useRef<ReturnType<typeof setTimeout>>();
  /** The place the film is still to be taken to (ms): a player may tell the length only after it has begun, and takes no place before. */
  const due = useRef(0);
  const report = () => { const el = video.current; if (el && due.current === 0 && Number.isFinite(el.duration)) p.onProgress(el.currentTime * 1000, el.duration * 1000); };

  /** Which of the two buttons over an intro the remote is on. The controls that come by themselves leave it there. */
  const onSkips = (): string | null => { const on = document.activeElement as HTMLElement | null; return on?.closest(".vod-skips") ? on.dataset.focus ?? null : null; };
  const pausedNow = useRef(paused);
  pausedNow.current = paused;
  const wake = () => {
    clearTimeout(hide.current);
    if (pausedNow.current) return; // a paused picture keeps its controls, as a channel does
    hide.current = setTimeout(() => setShown(false), p.settings.osdSeconds * 1000);
  };
  const show = (focus?: string) => {
    setShown(true);
    wake();
    if (focus) setTimeout(() => { if (focus !== "vod-play" || !onSkips()) focusFirst(document, focus); }, 16);
  };
  /** A window closed: the controls are here with the remote on the button it came from (it was on nothing, behind hidden controls). */
  const closeDialog = () => {
    const from = dialog;
    setDialog(null);
    if (!card && state !== "failed") show(from ? `vod-${from}` : undefined);
  };
  useEffect(() => { setDismissed(false); last.current = p.startMs; due.current = 0; setPos(p.startMs); show("vod-play"); }, [p.url]);

  // A site opens slower than the controls stay: they come with its first picture.
  useEffect(() => { if (begun && site && !p.suspended && dialog === null) show("vod-play"); }, [begun]);
  // The TV gives the sound only after a press: the remote stands on the button for it.
  useEffect(() => { if (site?.waits && begun && !p.suspended && dialog === null) show("vod-mute"); }, [site?.waits]);

  // Each time an engine has the picture (the first time, or after a restart) it goes to the place reached.
  useEffect(() => {
    const el = video.current;
    if (!el) return;
    const goThere = () => {
      if (due.current === 0 || !Number.isFinite(el.duration)) return;
      const to = due.current / 1000;
      due.current = 0;
      el.currentTime = to;
    };
    const onMeta = () => { due.current = last.current > 1000 ? last.current : 0; goThere(); };
    const onTime = () => {
      goThere();
      if (due.current > 0) return;
      if (el.currentTime > 0) last.current = el.currentTime * 1000;
      setPos(Math.floor(el.currentTime) * 1000); // by whole seconds, as it is shown: four draws a second were for nothing
      if (Number.isFinite(el.duration)) setDur(el.duration * 1000);
    };
    // The end: the next episode when it plays by itself; off, the controls come back on the last picture (Android
    // stays too); a single film closes as before.
    const onEnded = () => {
      report();
      if (sleep === "end") { setVodSleep(null); p.onExit(); }
      else if (inList && autoNext) { setDialog(null); setUpNext(WAIT_NEXT_S); }
      else if (autoNext && !dismissed && p.next) p.next.play(); // "Cancel" on the card holds to the very end
      else if (p.next) show("vod-play"); else p.onExit();
    };
    el.addEventListener("loadedmetadata", onMeta);
    el.addEventListener("timeupdate", onTime);
    el.addEventListener("ended", onEnded);
    const save = setInterval(report, SAVE_EVERY_MS);
    return () => { el.removeEventListener("loadedmetadata", onMeta); el.removeEventListener("timeupdate", onTime); el.removeEventListener("ended", onEnded); clearInterval(save); };
  }, [p.url, p.next, autoNext, dismissed, sleep]);
  useEffect(() => { if (paused) { report(); setShown(true); } wake(); }, [paused]);

  // The next episode: its card in the last 30 s before it starts, which is 8 s before this one ends.
  const left = dur > 0 ? dur - pos : Infinity;
  // The card counts down to a start that happens by itself, so it is shown only while autoplay is on.
  const card = inList ? upNext !== null : autoNext && !dismissed && left <= NEXT_EPISODE_AT_END_MS + NEXT_EPISODE_CARD_MS && left > 0;
  // A video its owner shows on YouTube alone: the list goes on past it, as it does at an end. One cut off in the middle stays (#6596).
  useEffect(() => { if (state === "failed" && !begun && inList && autoNext && !offlineNow() && !site?.closed) setUpNext((n) => n ?? WAIT_NEXT_S); }, [state, inList]);
  useEffect(() => {
    if (upNext === null || p.suspended) return;
    const id = setTimeout(() => { if (document.hidden) return setUpNext(WAIT_NEXT_S); if (upNext > 1) setUpNext(upNext - 1); else p.next?.play(); }, 1000);
    return () => clearTimeout(id);
  }, [upNext, p.suspended]);
  useEffect(() => { if (!inList && autoNext && p.next && !dismissed && dur > 0 && left <= NEXT_EPISODE_AT_END_MS) { report(); p.next.play(); } }, [left <= NEXT_EPISODE_AT_END_MS]);
  // Not from under an open window: the card takes the remote once that is closed.
  useEffect(() => { if (card && !dialog) focusFirst(document, "vod-next-now"); }, [card, dialog === null]);

  // The ads and the intro: a button over the picture that goes by itself once its line has filled. Back leaves the part to
  // play, and so does winding back into one that was already left.
  const playing = p.series?.episodes.find((e) => e.id === p.series?.current) ?? null;
  const marks = useSkips(!p.trailer, p.url, p.item, p.kind, playing, p.settings);
  const mode = p.settings.skipParts;
  const here = begun && !card && !site?.ad ? skipAt(marks, pos / 1000, dur / 1000) : null;
  const part = here && mayGo(mode, here.kind) !== null ? here : null;
  const met = useRef<{ from: number; at: number; auto: boolean; mode: string } | null>(null);
  const seen = useRef<number[]>([]);
  const [kept, setKept] = useState<number | null>(null);
  if (!part) met.current = null;
  else if (met.current?.from !== part.from || met.current.mode !== mode) met.current = { from: part.from, at: pos / 1000, mode, auto: part.sure && mayGo(mode, part.kind) === true && seen.current.indexOf(part.from) < 0 };
  useEffect(() => { if (!part) setKept(null); }, [part === null]);
  useEffect(() => { seen.current = []; }, [p.url]);
  const skip = part && kept !== part.from && dialog === null && !p.suspended && state !== "failed" ? part : null;
  const waited = skip && met.current?.auto ? Math.max(0, pos / 1000 - met.current.at) : null;
  const skipOn = () => { if (!skip) return; seen.current.push(skip.from); if (met.current) met.current.auto = false; pick(skip.to >= dur / 1000 ? dur - 1000 : skip.to * 1000); };
  const letPlay = () => { if (skip) setKept(skip.from); };
  // The remote comes to the buttons as they appear, and again when the controls leave: there is nothing else to press then.
  const greeted = useRef<number | null>(null);
  useEffect(() => { if (!part) greeted.current = null; }, [part === null]);
  useEffect(() => {
    if (!skip || compactLayout() || (shown && greeted.current === skip.from)) return;
    greeted.current = skip.from;
    const id = setTimeout(() => { if (!onSkips()) focusFirst(document, SKIP); }, 30);
    return () => clearTimeout(id);
  }, [skip?.from, shown]);
  useEffect(() => { if (waited !== null && waited >= SKIP_WAIT_S && !paused) skipOn(); }, [waited]);

  // The speed: told to the element again whenever a player opens on it (a new source starts at 1). A decoder that takes
  // the number and plays on at its own is found by the clock, and the button leaves.
  const [rate, setRateState] = useState(() => vodSpeed(itemKey));
  const setRate = (v: number) => { setVodSpeed(itemKey, v); setRateState(v); };
  const canSpeed = speedOffered(engine, dur) && (!site || site.speeds);
  useEffect(() => {
    const el = video.current;
    if (!el || !canSpeed || !engine) return;
    let since: { wall: number; media: number } | null = null;
    const fresh = () => { since = null; };
    const say = () => { fresh(); try { if (el.playbackRate !== rate) el.playbackRate = rate; } catch { /* judged by the clock */ } };
    say();
    const events = ["waiting", "pause", "seeking", "seeked"];
    el.addEventListener("loadedmetadata", say);
    el.addEventListener("playing", say);
    events.forEach((e) => el.addEventListener(e, fresh));
    const look = rate === 1 ? undefined : setInterval(() => {
      if (el.paused || el.seeking || document.hidden) { since = null; return; }
      const now = { wall: Date.now(), media: el.currentTime * 1000 };
      if (!since) { since = now; return; }
      if (now.wall - since.wall < SPEED_LOOK_MS) return;
      const holds = speedHolds(rate, now.media - since.media, now.wall - since.wall);
      clearInterval(look);
      if (!holds) { refuseSpeed(engine); setRate(1); try { el.playbackRate = 1; } catch { /* it never took it */ } }
    }, 500);
    return () => {
      clearInterval(look);
      el.removeEventListener("loadedmetadata", say);
      el.removeEventListener("playing", say);
      events.forEach((e) => el.removeEventListener(e, fresh));
    };
  }, [rate, canSpeed, engine]);

  // The film's own page (VodDetails) over the player: the film waits under it, and goes on when the page is closed.
  const waits = useRef(false);
  const places = useMemo(() => (dialog === "about" ? p.series?.places() : undefined), [dialog === "about"]); // read once, as the page opens
  const openAbout = () => {
    waits.current = false;
    setDialog("about");
  };
  // One that was still loading as the page opened starts under it: it is stopped then.
  useEffect(() => { if (dialog === "about" && state === "playing" && !paused && !waits.current) { waits.current = true; togglePause(); } }, [dialog, state, paused]);
  /** [go]: "Continue watching" on the page. It plays on even when the film was paused before the page was opened. */
  const closeAbout = (go = false) => {
    if ((go || waits.current) && pausedNow.current) togglePause();
    waits.current = false;
    closeDialog();
  };

  // The settings (or a question) are gone from over the film: the remote is back on the controls.
  const covered = useRef(false);
  useEffect(() => {
    if (p.suspended) { covered.current = true; return; }
    if (covered.current && state !== "failed" && !card) show("vod-settings");
    covered.current = false;
  }, [p.suspended]);

  // Sleep timer: the end of the film, or so many minutes.
  useEffect(() => {
    if (sleep === null || sleep === "end") return;
    const id = setInterval(() => { if (Date.now() >= sleep.at) { setSleep(null); report(); p.onExit(); } }, 5_000);
    return () => clearInterval(id);
  }, [sleep]);

  /** Settings > seek step (default 10 s): the arrows and the media keys wind by it (PlayerHud, PlaybackSession onFastForward). */
  const stepS = Math.max(1, p.settings.seekStep || 10);
  const seek = (by: number): boolean => {
    const el = video.current;
    if (!el || !Number.isFinite(el.duration)) return false;
    due.current = 0;
    el.currentTime = Math.max(0, Math.min(el.duration - 1, el.currentTime + by));
    setPos(el.currentTime * 1000);
    return true;
  };
  /** Wound with the controls hidden: how far in this run of presses, said at its side of the picture for a moment. */
  const [wound, setWound] = useState({ by: 0, on: false });
  const windEnd = useRef<ReturnType<typeof setTimeout>>();
  const winding = useRef(false);
  winding.current = wound.on;
  const wind = (by: number) => {
    if (!seek(by)) return;
    setWound((w) => ({ by: w.on && (w.by > 0) === (by > 0) ? w.by + by : by, on: true }));
    clearTimeout(windEnd.current);
    windEnd.current = setTimeout(() => setWound((w) => ({ ...w, on: false })), WOUND_MS);
  };
  /** "Cancel" on the next episode's card: the controls that stood under it take the remote again. */
  const dismiss = () => { setDismissed(true); if (shown) show("vod-play"); };
  const pick = (ms: number) => { const el = video.current; if (el) seek(ms / 1000 - el.currentTime); wake(); };
  const leave = () => { setVodSleep(null); report(); p.onExit(); };

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (p.suspended) return; // a reminder asks over the film
      const swallow = () => { e.stopPropagation(); e.preventDefault(); };
      const k = remoteKey(e);
      if (dialog) { if (isBack(e)) { swallow(); if (dialog === "about") closeAbout(); else closeDialog(); } return; }
      const onCard = (document.activeElement as HTMLElement | null)?.closest(".ch-next") !== null;
      if (isBack(e) && e.repeat) return; // a held Back is counted by installDpad (about a second closes the app)
      // The buttons over an ad or an intro have the remote first, whatever stands under them.
      const press = skip ? skipPress(k, isBack(e), onSkips(), shown, e.repeat, winding.current) : null;
      if (press) {
        swallow();
        if (press === "leave") skipOn(); else if (press === "watch") letPlay();
        else if (press === "to-leave" || press === "to-watch") focusFirst(document, press === "to-leave" ? SKIP : WATCH);
        else if (press === "controls") { show(); setTimeout(() => focusFirst(document, "vod-play"), 16); }
        if (shown && (press === "leave" || press === "watch")) show("vod-play");
        return;
      }
      // Space stops the film and starts it whatever button is lit, the controls come with it.
      if ((e.key === " " || e.keyCode === 32) && !onCard && state === "playing") { swallow(); if (!e.repeat) { togglePause(); show("vod-play"); } return; }
      if (isBack(e)) { swallow(); if (upNext !== null) leave(); else if (card) dismiss(); else if (shown) { clearTimeout(hide.current); setShown(false); } else leave(); return; }
      if (state === "failed" || onCard || upNext !== null) return; // the error screen and the card have their own buttons
      if (shown && (k === "rewind" || k === "forward")) { swallow(); seek(k === "rewind" ? -stepS : stepS); wake(); return; }
      // Media Next / Previous: the next / previous episode of the queue; Stop pauses, as the media session does (not with the HUD hidden:
      // there any key only brings the HUD, Android's catch box takes it first).
      if ((shown || inList) && (k === "next" || k === "prev")) { swallow(); if (!e.repeat) { const to = k === "next" ? p.next : p.prev; if (to) { report(); to.play(); } } return; }
      if (shown && k === "stop") { swallow(); if (!e.repeat && !paused) togglePause(); wake(); return; }
      if (!shown) {
        swallow();
        // Winding leaves the picture clear; any other key only brings the controls back (Android catch box).
        if (k === "left" || k === "right" || k === "rewind" || k === "forward") { wind(k === "left" || k === "rewind" ? -stepS : stepS); return; }
        if (e.repeat) return;
        // OK and the pause key stop the film at once, no second press on the button.
        if (state === "playing" && !site?.ad && (k === "ok" || k === "playPause" || k === "pause" || k === "play")) { if (k === "pause" ? !paused : k === "play" ? paused : true) togglePause(); }
        show("vod-play");
        return;
      }
      if (k === "playPause" || k === "play" || k === "pause") { swallow(); togglePause(); wake(); return; }
      const onBar = (document.activeElement as HTMLElement | null)?.dataset.focus === "tp-bar";
      if (onBar && (k === "left" || k === "right")) { swallow(); seek(k === "left" ? -stepS : stepS); wake(); return; }
      // The bar is as wide as the screen: down from it is Play, not the key at its left end.
      if (onBar && k === "down") { swallow(); focusFirst(document, "vod-play"); wake(); return; }
      // The remote is on nothing (a click on the picture took it): the arrow lights Play up, the next one goes on from there.
      const on = document.activeElement as HTMLElement | null, arrow = k === "up" || k === "down" || k === "left" || k === "right";
      if (arrow && !on?.closest(".tb-hud")) { swallow(); show("vod-play"); return; }
      // The tiles stand wider than the keys over them: up from any of them is the nearest key, not the bar past them.
      if (k === "up" && on?.closest(".vod-tiles")) { swallow(); nearestKey(on)?.focus(); wake(); return; }
      wake(); // the arrows between the buttons and OK on one are the page's own
    };
    document.addEventListener("keydown", onKey, true);
    return () => document.removeEventListener("keydown", onKey, true);
  }, [state, card, shown, dialog, p.url, p.next, p.prev, paused, stepS, p.suspended, skip?.from]);
  useEffect(() => { if (state === "failed") { const id = setTimeout(() => focusFirst(document, "vod-retry"), 150); return () => clearTimeout(id); } return undefined; }, [state]);
  useEffect(() => () => { clearTimeout(hide.current); clearTimeout(windEnd.current); report(); }, []);

  const look = useZoomStyle(video, aspect);
  const words = pcWords();
  const failed = state === "failed" && !p.onFailed;
  // As on a channel: the sound with a choice to make, the subtitles with any.
  // A phone has its own keys for the sound and its own way back to the film's page and the settings: only what is for this film stands there.
  const phone = compactLayout();
  const tiles: FilmTile[] = [
    ...(p.series && p.series.episodes.length > 1 ? [{ id: "vod-episodes", icon: "list" as const, label: t("sa_content_episodes"), run: () => setDialog("episodes") }] : []),
    ...(p.onFavorite ? [{ id: "vod-fav", icon: p.favorite ? "favorite_fill" as const : "favorite" as const, label: t(p.favorite ? "tbFavorited" : "tbFavorite"), active: p.favorite, run: () => { p.onFavorite?.(); wake(); } }] : []),
    ...(showSubtitleTile(tracks.subs) ? [{ id: "vod-subs", icon: "subtitle" as const, label: t("pfSubtitles"), run: () => setDialog("subs") }] : []),
    ...(showAudioTile(tracks.audio) || askSound ? [{ id: "vod-audio", icon: "audio" as const, label: t("pfAudio"), run: askSound ?? (() => setDialog("audio")) }] : []),
    ...(marks && marks.parts.length > 0 && p.onSkipParts ? [{ id: "vod-skips", icon: "skip" as const, label: kinoWords().skipTile as string, run: () => setDialog("skips") }] : []),
    ...(canSpeed ? [{ id: "vod-speed", icon: "speed" as const, label: rate === 1 ? t("vodSpeed") : speedText(rate), active: rate !== 1, run: () => setDialog("speed") }] : []),
    { id: "vod-aspect", icon: "aspect", label: t("tbAspect"), active: aspect !== "fit", run: () => setDialog("aspect") },
    ...(site && (!phone || site.muted) ? [{ id: "vod-mute", icon: site.muted ? "volume_mute" as const : "volume_high" as const, label: phone ? t("pfAudio") : site.muted ? words.unmute : words.mute, active: site.muted, run: () => { site.setMuted(!site.muted); wake(); } }] : []),
    { id: "vod-sleep", icon: "clock", label: t("tbSleep"), active: sleep !== null, run: () => setDialog("sleep") },
    ...(p.item && p.kind && !p.trailer && !phone ? [{ id: "vod-about", icon: "info" as const, label: t("vodAbout"), run: openAbout }] : []),
    ...(p.onOpenSettings && !phone ? [{ id: "vod-settings", icon: "settings" as const, label: t("navSettings"), run: () => { clearTimeout(hide.current); setShown(false); p.onOpenSettings?.(); } }] : []),
    ...(canExit() ? [{ id: "vod-exit", icon: "power" as const, label: t("sa_common_exit"), run: () => { leave(); exitApp(); } }] : []),
  ];
  const go = (to: { label: string; play: () => void } | null | undefined) => (to ? { label: to.label, run: () => { report(); to.play(); } } : null);
  // A mouse or an air remote: moving it brings the controls, a click on the picture itself shows or hides them.
  const free = !failed && !card && dialog === null && !p.suspended && !site?.ad;
  const onMove = (e: MouseEvent) => { if (free && document.documentElement.getAttribute("data-input") !== "touch" && (e.movementX !== 0 || e.movementY !== 0)) { if (!shown) show("vod-play"); else wake(); } };
  const onPicture = (e: MouseEvent) => {
    if (!free || (e.target as HTMLElement | null)?.closest("button, .tb-time, .ch-next, .vod-skip, [data-modal]")) return;
    if (shown) { clearTimeout(hide.current); setShown(false); } else show("vod-play");
  };
  return (
    <div class="player pv vod-player" onClick={onPicture} onMouseMove={onMove}>
      <video poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7" ref={video} class="video pv-video" style={look} autoplay playsInline />
      {site ? <SiteFrame site={site} zoom={look.transform} /> : null}
      {/* Settings › player clock, over the whole picture (PlayerCornerClock.kt). */}
      {p.settings.playerClock ? (
        <CornerClock size={p.settings.clockSize} weight={p.settings.clockWeight} bg={p.settings.clockBg} color={p.settings.clockColor} alpha={p.settings.clockAlpha} corner={p.settings.clockCorner} />
      ) : null}
      {p.item && state !== "failed" && !site?.ad ? <FilmWait name={p.title} {...mark} subtitle={p.subtitle} done={site ? site.come : come} over={begun} /> : null}
      <Loading on={state === "loading" && (begun || !p.item)} />
      <Presence show={wound.on && !shown && !failed && dialog === null}>
        {(out) => (
          <div class={`vod-wound ${wound.by < 0 ? "left" : "right"}${out ? " out" : ""}`}>
            <TransportIcon name={wound.by < 0 ? "back" : "fwd"} />
            <b>{t("seconds", { n: Math.abs(wound.by) })}</b>
            <span>{hms(pos)}</span>
          </div>
        )}
      </Presence>
      <Presence show={shown && !failed && !card && dialog === null && !site?.ad && (!site || begun)}>
        {(out) => (
          <FilmHud out={out}
            title={p.title} subtitle={p.subtitle ?? null} position={pos} duration={dur} paused={paused}
            clock={infoClockPlace(p.settings)} textSize={Math.min(3, Math.max(0, p.settings.infoText | 0))} tiles={tiles}
            onBack={leave} onPlayPause={() => { togglePause(); wake(); }} onWind={(f) => { seek(f ? stepS : -stepS); wake(); }} onPick={pick}
            prev={go(p.prev)} next={go(p.next)} inList={inList} onStartOver={() => pick(0)} />
        )}
      </Presence>
      {skip ? (
        <div class={`vod-skips${shown ? " up" : ""}`}>
          <button type="button" class="st-focusable vod-skip" data-focus={SKIP} aria-label={kinoWords()[`skip-${skip.kind}`]} onClick={() => { skipOn(); if (shown) show("vod-play"); }}>
            {waited !== null ? <i style={{ transform: `scaleX(${Math.min(1, (waited + 1) / SKIP_WAIT_S)})` }} /> : null}
            <span>{kinoWords()[phone ? "skipNow" : `skip-${skip.kind}`]}</span>
          </button>
          <button type="button" class="st-focusable vod-skip" data-focus={WATCH} onClick={() => { letPlay(); if (shown) show("vod-play"); }}><span>{t("homeMenuWatch")}</span></button>
        </div>
      ) : null}
      {upNext !== null && p.next ? (
        <div class="vod-upnext ch-next" role="dialog" aria-label={kinoWords().clipNext}>
          <div class="vod-upnext-in">
            <span class="vod-upnext-pic">{p.next.pic ? <img src={p.next.pic} alt="" decoding="async" /> : null}</span>
            {failed ? <div class="vod-upnext-in-say">{kinoWords().clipFailed}</div> : null}
            <div class="vod-upnext-in-say">{(kinoWords()[p.next.as === "episode" ? "clipEpisode" : p.next.as === "part" ? "clipPart" : "clipNext"] as string).replace("{n}", String(upNext))}</div>
            <div class="vod-upnext-name">{p.next.label}</div>
            <div class="vod-upnext-keys">
              <button type="button" class="st-focusable vod-upnext-key" data-focus="vod-next-now" onClick={() => p.next?.play()}>
                <i style={{ transform: `scaleX(${Math.min(1, (WAIT_NEXT_S - upNext + 1) / WAIT_NEXT_S)})` }} /><span>{t("vodPlayNow")}</span>
              </button>
              <button type="button" class="st-focusable vod-upnext-key" data-focus="vod-next-cancel" onClick={leave}><span>{kinoWords().clipOut}</span></button>
            </div>
          </div>
        </div>
      ) : null}
      {card && upNext === null && p.next ? (
        <div class="ch-next" role="dialog" aria-label={t("vodNextIn", { n: Math.ceil((left - NEXT_EPISODE_AT_END_MS) / 1000) })}>
          <div class="ch-next-title">{t("vodNextIn", { n: Math.max(0, Math.ceil((left - NEXT_EPISODE_AT_END_MS) / 1000)) })}</div>
          <div class="ch-next-sub">{p.next.label}</div>
          <div class="ch-next-actions">
            <Button small id="vod-next-now" icon="play" text={t("vodPlayNow")} onClick={() => { report(); p.next?.play(); }} />
            <Button small id="vod-next-cancel" text={t("confirmCancel")} onClick={dismiss} />
          </div>
        </div>
      ) : null}
      {failed && upNext === null ? <PlayerError onRetry={retry} retryId="vod-retry" reason={reason} {...(clip ? { title: kinoWords()[site?.closed ? "clipClosed" : begun ? "clipBroke" : "clipFailed"] as string } : {})} /> : null}
      {dialog === "aspect" ? <AspectDialog value={aspect} onClose={closeDialog} onPick={(a) => { pickZoom(a); closeDialog(); }} /> : null}
      {dialog === "audio" || dialog === "subs" ? (
        <TrackDialog kind={dialog === "audio" ? "audio" : "subtitle"} tracks={dialog === "audio" ? tracks.audio : tracks.subs} onClose={closeDialog}
          onPick={(x) => { closeDialog(); if (dialog === "audio") { if (x) { if (engine === "avplay") rememberPlayer(itemKey, "avplay"); selectAudio(x); } } else selectSubtitle(x); }} />
      ) : null}
      {dialog === "speed" ? <SpeedDialog value={rate} onClose={closeDialog} onPick={(v) => { setRate(v); closeDialog(); }} /> : null}
      {dialog === "skips" ? <SkipDialog value={mode} onClose={closeDialog} onPick={(v) => { p.onSkipParts?.(v); closeDialog(); }} /> : null}
      {dialog === "about" && p.item && p.kind ? (
        <VodDetails item={p.item} kind={p.kind} settings={p.settings} watching={{ episode: p.series?.current ?? "", resume: () => closeAbout(true) }} onClose={() => closeAbout()}
          library={p.library ? { source: p.library.source, onOpen: (item, kind) => { setVodSleep(null); report(); p.library?.onOpen(item, kind); } } : undefined}
          source={{ episodes: () => Promise.resolve([...(p.series?.episodes ?? [])]) }} progressOf={(id) => places?.(id)}
          favorite={p.favorite ?? false} onFavorite={() => p.onFavorite?.()} onWatched={() => undefined} onPlayMovie={() => closeAbout(true)}
          onPlayEpisode={(_show, _all, e) => { if (e.id === p.series?.current) closeAbout(true); else { report(); p.series?.play(e); } }} />
      ) : null}
      {dialog === "episodes" && p.series ? (
        <EpisodesDialog episodes={p.series.episodes} current={p.series.current} places={p.series.places} onClose={closeDialog}
          onPick={(e) => { if (e.id === p.series?.current) { closeDialog(); return; } setDialog(null); report(); p.series?.play(e); }} />
      ) : null}
      {dialog === "sleep" ? (
        <SleepDialog leftMs={sleepLeft(sleep, Date.now(), left)} endLabel={dur > 0 ? t("tbSleepEndMovie") : null} onClose={closeDialog}
          onPick={(m) => {
            closeDialog();
            setSleep(sleepFor(m, Date.now()));
          }} />
      ) : null}
    </div>
  );
}
