import { note } from "./journal";
import { useCallback, useEffect, useRef, useState } from "preact/hooks";
import { OLD_TV, offlineNow } from "../platform/oldTv";
import { detectPlatform } from "../platform";
import { REVIVE_MS, REVIVES, stallWait, STEADY_MS } from "./stall";
import { watchWake } from "./wake";
import { repaintVideo } from "../platform/repaint";
import type { Channel } from "@skmate/core";
import {
  agentOf, audioToSelect, classifyFailure, defaultEngines, engineMemory, itemPrefs, PlayerLadder, probeFailure, subtitleAction, SUBTITLES_OFF,
  type EngineFacts, type EnginePreference, type FailureReason, type PlayerEngine, type TrackOption, type TrackSource,
  probeStream,
} from "@skmate/player";

export type PlayState = "loading" | "playing" | "failed";

/** A quick Up/Down zapping must not open a stream per key press: only the channel the finger stops on is opened. */
export const ZAP_SETTLE_MS = 250;
/** A channel opened after a rest this long (not in the middle of a zapping run) starts at once, without waiting for the settle time. */
export const ZAP_RUN_MS = 700;
/**
 * How long a channel waits before it is opened, [sinceLast] ms after the one before. Samsung takes more: its player
 * opened and closed in quick turns can hang the whole app until the TV is restarted (Tizen 9, #3294).
 */
export function zapSettle(sinceLast: number, tizen: boolean): number {
  if (sinceLast > (tizen ? 1200 : ZAP_RUN_MS)) return 0;
  return tizen ? 500 : ZAP_SETTLE_MS;
}
let lastTuneAt = 0;
/** A channel that took this long to show its picture is written to the journal, with where the time went (#4331). */
export const SLOW_OPEN_MS = 3_000;
/** "5.2s: waited 0.5, native 4.0, hlsjs 0.7": the pause before opening, then each player tried, in seconds. */
export function openTimes(asked: number, tries: ReadonlyArray<{ id: string; at: number }>, done: number): string {
  const s = (ms: number) => (Math.max(0, ms) / 1000).toFixed(1);
  const parts = tries.map((x, i) => `${x.id} ${s((tries[i + 1]?.at ?? done) - x.at)}`);
  const wait = (tries[0]?.at ?? done) - asked;
  return `${s(done - asked)}s: ${(wait >= 50 ? [`waited ${s(wait)}`] : []).concat(parts).join(", ")}`;
}
/** An engine said it plays, the element still stands paused this long after: it is told to play. */
const OPENED_PAUSED_MS = 1500;

/**
 * Plays [channel] on [video]: the engines in turn, a settle delay for zapping, an automatic restart
 * when the picture freezes. Everything about *how* it plays; the screen only shows the state.
 */
export interface PlaybackOptions {
  engine: EnginePreference;
  bufferSeconds: number;
  openTimeoutMs: number;
  autoRestart: boolean;
  /** Timeshift: open the live stream this many seconds behind its edge (on hls.js); 0 or absent for live. */
  liveBehindSeconds?: number;
  /** A multiview tile without the sound takes no picture taller than this many lines. */
  maxHeight?: number;
  /**
   * Android "Stop retrying after" (LiveTuneController.startAlarm): the whole tune — every engine and every copy of
   * the channel — gets this long to show a picture, then the error screen. 0 or absent: no limit. A channel that
   * opened stands the alarm down; a later stall is the restart's business, not this one's.
   */
  tuneBudgetMs?: number;
  /** Android "Detailed playback log": every try, fallback, restart and give-up goes to the console. */
  log?: boolean;
  /** The item whose audio / subtitle choice is remembered (a channel, a film, a whole series); absent: none. */
  trackKey?: string;
  /**
   * The error screen names the reason (2.5.2): after giving up, one short request to the address asks it, when the
   * engines did not say. Only the screens that show a reason ask (the player, a film); a preview or a tile does not.
   */
  explain?: boolean;
  /**
   * A live channel: after the TV wakes from a sleep (switched off with the remote, the app kept frozen) it is tuned
   * again at the broadcast's edge instead of running on from what was buffered at switch-off. Absent for a recording
   * or a film, which go on from where they stood.
   */
  live?: boolean;
  /** Settings › User-Agent: sent where the playlist names none (only Samsung's own player can send it). */
  userAgent?: string;
}

/** A sleep shorter than this (a look at the TV's own menu) leaves the picture as it is. */
const WAKE_SLEEP_MS = 30_000;

export interface Tracks { audio: TrackOption[]; subs: TrackOption[] }
const NO_TRACKS: Tracks = { audio: [], subs: [] };

/** hls.js before the page's own decoder; off by default. `localStorage.setItem("skmate.hlsfirst", "0" | "1")` overrides it, to compare the two orders on a stream. */
function hlsFirstHere(): boolean {
  try { const v = localStorage.getItem("skmate.hlsfirst"); if (v === "0") return false; if (v === "1") return true; } catch { /* no storage: the default */ }
  return false; // not measured to be faster yet (a provider that is slow to start hides the difference), so the TV order stays
}

/**
 * Gives the element's decoder back at once. A TV has one hardware video decoder: a <video> that still holds a stream
 * (an engine that was still opening is not stopped by the ladder until it gives up, and an element taken off the page
 * keeps its stream until it is collected) leaves the next player's <video> without a picture ("native: timeout").
 * Called whenever a stream is left: another channel, the screen closing (preview, player, multiview tile, film).
 */
export function releaseVideo(el: HTMLVideoElement): void {
  try {
    el.pause();
    el.removeAttribute("src");
    el.load();
  } catch { /* already empty */ }
}

const sameTracks = (a: readonly TrackOption[], b: readonly TrackOption[]) =>
  a.length === b.length && a.every((x, i) => { const y = b[i] as TrackOption; return x.id === y.id && x.selected === y.selected && x.label === y.label && x.lang === y.lang; });

/** The playlist's headers, with [agent] as the User-Agent where they name none. */
export function withAgent(headers: Record<string, string> | undefined, agent: string | undefined): Record<string, string> | undefined {
  const a = agent?.trim();
  if (!a || agentOf(headers) !== null) return headers;
  return { ...(headers ?? {}), "User-Agent": a };
}

export function usePlayback(
  video: { current: HTMLVideoElement | null },
  channel: Channel,
  o: PlaybackOptions,
  /** Copies of this channel to try, in order, when it does not open (see `pickMirrors`). */
  mirrors: readonly Channel[] = [],
) {
  const [state, setState] = useState<PlayState>("loading");
  const [engine, setEngine] = useState<string | null>(null);
  const [paused, setPaused] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const [tracks, setTracks] = useState<Tracks>(NO_TRACKS);
  // 0 = the channel itself, n = the n-th copy.
  // Kept with the channel it belongs to: the next channel must not open its own n-th copy first.
  const [hopped, setHopped] = useState({ url: channel.url, n: 0 });
  const hop = hopped.url === channel.url ? hopped.n : 0;
  const source0 = hop > 0 ? mirrors[hop - 1] ?? channel : channel;
  const restarts = useRef(0);
  /** The channel that has shown a picture since it was chosen, and how often it was brought back after giving up. */
  const played = useRef<{ url: string; back: number } | null>(null);
  /** The running tune's deadline: set when a channel (or Retry) starts one, null once a picture came or with no budget. */
  const tune = useRef<{ url: string; deadline: number | null } | null>(null);
  const trackSource = useRef<TrackSource | null>(null);
  /** The engine that plays now: what it knows of the stream goes to the info (Android StreamFacts). */
  const playingEngine = useRef<PlayerEngine | null>(null);
  /** Why the channel did not open, once known (Android ErrorInfo.reason, 2.5.2): the engines' words, else a probe. */
  const [reason, setReason] = useState<FailureReason | null>(null);
  const keyRef = useRef(o.trackKey);
  keyRef.current = o.trackKey;

  useEffect(() => {
    const el = video.current;
    if (!el) return;
    const log = (line: string) => { if (o.log) console.info(`[player] ${line}`); };
    // Why an engine gave up goes to the console: the one line that tells a codec problem from a dead stream.
    // Only Samsung's own player sends it: elsewhere a set agent would only push the stream off the TV's decoder.
    const headers = withAgent(source0.headers, detectPlatform() === "tizen" ? o.userAgent : undefined);
    const engines = defaultEngines({ preference: o.engine, agentFirst: agentOf(headers) !== null, hlsFirst: hlsFirstHere(), bufferSeconds: o.bufferSeconds, liveBehindSeconds: o.liveBehindSeconds, ...(o.maxHeight ? { maxHeight: o.maxHeight } : {}) });
    // On "Auto" the player that opened this stream last time goes first (no wait for the others to give up).
    const auto = (o.engine ?? "auto") === "auto" && !o.liveBehindSeconds && !o.maxHeight;
    const asked = Date.now();
    const tries: Array<{ id: string; at: number }> = [];
    const ladder = new PlayerLadder(
      auto ? engineMemory.order(engines, source0.url) : engines,
      { onFail: (f) => { if (f.reason !== "timeout") said.push(f.message); console.warn(`[player] ${f.message}`); }, onTry: (id) => { tries.push({ id, at: Date.now() }); log(`'${source0.name}' trying ${id}`); } },
      { openTimeoutMs: o.openTimeoutMs, probe: probeStream },
    );
    let alive = true;
    setState("loading");
    setEngine(null);
    setPaused(false);
    setTracks(NO_TRACKS);
    setReason(null);
    trackSource.current = null;
    playingEngine.current = null;
    // What each engine said when it gave up; the last words that name a reason are the error screen's. The ladder's
    // own open timeout is not one: it says the picture did not come in time, not that the network failed.
    const said: string[] = [];
    // The player gave up: the reason from what the engines said, else one short request to the address.
    const explain = () => {
      const known = said.map(classifyFailure).filter((r): r is FailureReason => r !== null).pop() ?? null;
      if (known) { setReason(known); return; }
      if (!o.explain) return;
      if (offlineNow()) return; // the screen says "no internet" already
      const url = source0.url;
      void probeFailure(url).then((r) => {
        log(`probe after give-up: ${r.raw || "nothing"}`);
        if (!alive && gaveUpOn === url && r.reason) setReason(r.reason);
      });
    };
    let gaveUpOn: string | null = null;
    // A new channel (or Retry) is a fresh tune with the whole budget; a copy or a restart of it keeps what is left.
    if (!tune.current || tune.current.url !== channel.url) {
      tune.current = { url: channel.url, deadline: o.tuneBudgetMs && o.tuneBudgetMs > 0 ? Date.now() + o.tuneBudgetMs : null };
    }
    const outOfTime = () => tune.current?.deadline != null && Date.now() >= tune.current.deadline;
    let alarm: ReturnType<typeof setTimeout> | undefined;
    // The line went away for longer than the players wait, in the middle of watching: the channel comes back by itself
    // once the line does, instead of standing on the error until someone takes the remote.
    let revive: ReturnType<typeof setTimeout> | undefined;
    const comeBack = () => {
      const p = played.current;
      if (!o.live || !o.autoRestart || !p || p.url !== channel.url || p.back >= REVIVES) return;
      revive = setTimeout(() => {
        p.back++;
        log(`'${channel.name}' played before: trying again (${p.back} of ${REVIVES})`);
        tune.current = null;
        setHopped({ url: channel.url, n: 0 });
        setAttempt((n) => n + 1);
      }, REVIVE_MS);
    };
    const giveUp = (why: string) => {
      if (!alive) return;
      log(`'${channel.name}' — giving up: ${why}`);
      note("player", `${source0.url} giving up: ${why}`);
      alive = false; // nothing of this run may report any more
      clearTimeout(stall);
      clearTimeout(start);
      ladder.stop();
      releaseVideo(el);
      setState("failed");
      gaveUpOn = source0.url;
      explain();
      comeBack();
    };
    const armAlarm = () => {
      const at = tune.current?.deadline;
      if (at == null) return;
      alarm = setTimeout(() => giveUp(`no picture within ${Math.round((o.tuneBudgetMs ?? 0) / 1000)}s of tuning`), Math.max(0, at - Date.now()));
    };
    const standDown = () => { clearTimeout(alarm); if (tune.current) tune.current.deadline = null; };

    let stall: ReturnType<typeof setTimeout> | undefined;
    // Only a picture that was playing can freeze. While the channel is still opening, each player has its own time to
    // answer: counted from the start of opening, this began again from the first player before the second had its turn.
    let steady: ReturnType<typeof setTimeout> | undefined;
    const armStall = () => {
      clearTimeout(stall);
      if (!playingEngine.current) return;
      const wait = stallWait(restarts.current);
      stall = setTimeout(() => {
        if (!alive || !o.autoRestart || el.paused) return; // paused by the viewer meanwhile: it stays so
        restarts.current++;
        log(`'${channel.name}' picture frozen ${wait / 1000}s — opening it again`);
        setAttempt((n) => n + 1);
      }, wait);
    };
    // A freeze in the middle of watching goes into the report with how long and on which player: "it lags on my TV"
    // (#3449) said nothing to go on.
    let frozeAt = 0;
    const onWaiting = () => {
      clearTimeout(steady);
      if (!alive) return;
      if (!frozeAt && playingEngine.current) frozeAt = Date.now();
      setState("loading");
      armStall();
    };
    const onPlaying = () => {
      clearTimeout(stall);
      if (!alive) return;
      const froze = frozeAt ? Math.round((Date.now() - frozeAt) / 1000) : 0;
      frozeAt = 0;
      if (froze >= 3) note("player", `${source0.url} froze ${froze}s on ${playingEngine.current?.id ?? "?"}`);
      standDown();
      setState("playing");
      clearTimeout(steady);
      steady = setTimeout(() => { restarts.current = 0; if (played.current) played.current.back = 0; }, STEADY_MS);
      // Samsung: the picture's plane is drawn again once it plays, now and a moment later (sound with no picture, #1730).
      repaintVideo(el);
      setTimeout(() => { if (alive) repaintVideo(el); }, 400);
    };
    el.addEventListener("waiting", onWaiting);
    el.addEventListener("playing", onPlaying);

    // The tracks of the engine that plays; a remembered language is applied once per half (TrackMemory).
    let unwatch: (() => void) | null = null;
    const recall = { audioDone: false, subDone: false };
    const attach = (src: TrackSource) => {
      trackSource.current = src;
      const prefs = keyRef.current ? itemPrefs.get(keyRef.current) : null;
      const read = () => {
        if (!alive) return;
        const audio = src.audio();
        const subs = src.subtitles();
        if (!recall.audioDone && audio.length > 0) {
          recall.audioDone = true;
          const pick = audioToSelect(audio, prefs?.audio, prefs?.audioName);
          if (pick) { log(`audio: remembered '${prefs?.audio ?? prefs?.audioName}' → track ${pick.id}`); src.selectAudio(pick.id); }
        }
        if (!recall.subDone && subs.length > 0) {
          recall.subDone = true;
          const act = subtitleAction(subs, prefs?.sub);
          if (act.kind === "off") src.selectSubtitle(null);
          else if (act.kind === "select") src.selectSubtitle(act.track.id);
        }
        setTracks((cur) => (sameTracks(cur.audio, audio) && sameTracks(cur.subs, subs) ? cur : { audio, subs }));
      };
      unwatch = src.watch(read);
      read();
    };

    const source = { url: source0.url, ...(headers ? { headers } : {}), ...(o.live === false ? { fromStart: true } : {}) };
    const sinceLast = Date.now() - lastTuneAt;
    lastTuneAt = Date.now();
    const settle = zapSettle(sinceLast, detectPlatform() === "tizen");
    const start = setTimeout(() => {
      armAlarm();
      ladder.play(el, source).then(
        (e) => {
          if (!alive) return;
          log(`'${source0.name}' opened on ${e.id}`);
          const opened = Date.now();
          if (opened - asked >= SLOW_OPEN_MS) note("player", `${source0.url} opened in ${openTimes(asked, tries, opened)}`);
          if (auto) engineMemory.remember(source.url, e.id);
          setEngine(e.id); setState("playing"); clearTimeout(stall); standDown();
          playingEngine.current = e;
          if (played.current?.url !== channel.url) played.current = { url: channel.url, back: 0 };
          // Opened but left standing (a Tizen archive of the programme on air, #2283): nobody paused it, so it plays.
          // What the element was doing goes in the journal, so a report shows it.
          setTimeout(() => {
            // Samsung's own player draws on its own plane: the page's element stays empty and "paused" by design.
            if (!alive || e.id === "avplay" || !el.paused || el.ended) return;
            note("player", `${source0.url} opened on ${e.id} but stood paused (ready ${el.readyState}, at ${Math.round(el.currentTime)}s): playing it`);
            void el.play()?.catch?.(() => undefined);
          }, OPENED_PAUSED_MS);
          const src = e.tracks?.() ?? null;
          if (src) attach(src);
        },
        () => {
          if (!alive) return;
          clearTimeout(stall);
          if (outOfTime()) { giveUp(`no picture within ${Math.round((o.tuneBudgetMs ?? 0) / 1000)}s of tuning`); return; }
          if (hop < mirrors.length) { log(`'${channel.name}' trying copy ${hop + 1} of ${mirrors.length}`); setHopped({ url: channel.url, n: hop + 1 }); } // the next copy, not an error screen yet
          else { log(`'${channel.name}' — no engine left`); note("player", `${source0.url} no engine left (${said.slice(-2).join(" | ")})`); alive = false; gaveUpOn = source0.url; setState("failed"); explain(); comeBack(); }
        },
      );
    }, settle);

    return () => {
      alive = false;
      clearTimeout(start);
      clearTimeout(stall);
      clearTimeout(steady);
      clearTimeout(alarm);
      clearTimeout(revive);
      unwatch?.();
      trackSource.current = null;
      playingEngine.current = null;
      gaveUpOn = null;
      el.removeEventListener("waiting", onWaiting);
      el.removeEventListener("playing", onPlaying);
      ladder.stop();
      releaseVideo(el);
    };
  }, [source0.url, attempt, o.engine, o.bufferSeconds, o.openTimeoutMs, o.autoRestart, o.liveBehindSeconds, o.maxHeight, o.tuneBudgetMs, o.userAgent]);

  // A new channel starts with a fresh allowance of restarts.
  useEffect(() => { restarts.current = 0; }, [channel.url]);

  const retry = useCallback(() => { restarts.current = 0; tune.current = null; setHopped((h) => ({ ...h, n: 0 })); setAttempt((n) => n + 1); }, []);
  useEffect(() => (o.live ? watchWake(retry, WAKE_SLEEP_MS) : undefined), [o.live, retry]);
  const togglePause = useCallback(() => {
    const el = video.current;
    if (!el) return;
    if (el.paused) { void el.play().catch(() => undefined); setPaused(false); } else { el.pause(); setPaused(true); }
  }, []);

  // A pick in the dialog: applied now, and remembered for this item by its language (Android rememberAudioLang).
  const selectAudio = useCallback((t: TrackOption) => {
    trackSource.current?.selectAudio(t.id);
    if (keyRef.current) itemPrefs.rememberAudio(keyRef.current, t.lang, t.label);
  }, []);
  const selectSubtitle = useCallback((t: TrackOption | null) => {
    trackSource.current?.selectSubtitle(t ? t.id : null);
    if (keyRef.current) itemPrefs.rememberSubtitle(keyRef.current, t ? t.lang : SUBTITLES_OFF);
  }, []);

  const facts = useCallback((): EngineFacts | null => playingEngine.current?.facts?.() ?? null, []);

  return { state, engine, paused, retry, togglePause, via: hop > 0 ? source0 : null, tracks, selectAudio, selectSubtitle, reason, facts };
}
