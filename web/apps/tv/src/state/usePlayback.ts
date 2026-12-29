import { leaveSecure } from "../platform/msxPlain";
import { note } from "./journal";
import { isUnder, lies, under } from "./underPicture";
import { cameThrough, canTake, give, lostOnTheWay, runs, take, want } from "./handOver";
import { useCallback, useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import { OLD_TV, offlineNow } from "../platform/oldTv";
import { detectPlatform, LEAVING } from "../platform";
import { BROKE_TRIES, brokeWait, PausePlace, PictureWatch, QUICK_REVIVES, REVIVES, reviveWait, stallWait, STEADY_MS, WATCH_MS } from "./stall";
import { watchAway, watchWake } from "./wake";
import { channelKey } from "./favorites";
import { onSoundSetting, soundWanted } from "./soundSetting";
import { repaintOpening } from "../platform/repaint";
import type { Channel } from "@skmate/core";
import {
  agentOf, fetchRenditions, namedBy, SoundChoice, classifyFailure, defaultEngines, engineMemory, itemPrefs, PlayerLadder, probeFailure, secureTwin, TWIN_TIMEOUT_MS, subtitleAction, SUBTITLES_OFF,
  type EngineFacts, type EnginePreference, type FailureReason, type PlayerEngine, type TrackOption, type TrackSource,
  probeStream, streamWarmer, BUSY_RX, LIMIT_RX, falseStart, heldFor, putLast, inDesktop,
  pictureMoved,
} from "@skmate/player";

export type PlayState = "loading" | "playing" | "failed";

/** A quick Up/Down zapping must not open a stream per key press: only the channel the finger stops on is opened. */
export const ZAP_SETTLE_MS = 400;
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
/** What Samsung's own player loads of a live channel before its picture on the oldest TVs (Tizen 2.4, #4736): the rest comes while it plays. */
const OLD_START_SECONDS = 2;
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
/** A picture that came over from another screen has gone on by then, or it is opened anew. */
const ARRIVED_MS = 2500;
const ARRIVED_LATE_MS = 500;
/** [at] seconds lies in one of the ranges the element can seek to. */
export function reaches(ranges: Pick<TimeRanges, "length" | "start" | "end">, at: number): boolean {
  for (let i = 0; i < ranges.length; i++) if (at >= ranges.start(i) && at <= ranges.end(i)) return true;
  return false;
}
/** A recording that played less than this simply starts again. */
const RESUME_FROM_S = 15;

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
  /** A film: sound tracks the TV lists without a name are named by the film's own HLS playlist, asked once. */
  nameTracks?: boolean;
  /**
   * A live channel: after the TV wakes from a sleep (switched off with the remote, the app kept frozen) it is tuned
   * again at the broadcast's edge instead of running on from what was buffered at switch-off. Absent for a recording
   * or a film, which go on from where they stood.
   */
  live?: boolean;
  /** A recording opened again could not be wound to where it stood ([seconds] into it): the screen opens it from there. */
  onLostPlace?: (seconds: number) => void;
  /** The picture must stay silent: a player that cannot be muted is not used. */
  silent?: boolean;
  /** The picture stands in a small window (the preview, the player's channel list), not over the whole screen. */
  small?: boolean;
  /** This screen's live picture may go over into the next one's window (state/handOver.ts), */
  gives?: boolean;
  /** and this one takes such a picture instead of opening the channel again. */
  takes?: boolean;
  /** This screen turns small and whole again by itself (the channel list over the picture): what plays then goes on. */
  keeps?: boolean;
  /** Settings › User-Agent: sent where the playlist names none (only Samsung's own player can send it). */
  userAgent?: string;
}

/** A sleep shorter than this (a look at the TV's own menu) leaves the picture as it is. */
const WAKE_SLEEP_MS = 30_000;
/**
 * Behind the TV's own screen (Exit, Home, off, another app) the stream is let go at once: it used to wait 4 s, and a TV
 * that froze the app sooner kept the provider's connection open (#4992).
 */
const AWAY_MS = 0;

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
  a.length === b.length && a.every((x, i) => { const y = b[i] as TrackOption; return x.id === y.id && x.codec === y.codec && x.selected === y.selected && x.label === y.label && x.lang === y.lang; });

/** The playlist's headers, with [agent] as the User-Agent where they name none. */
export function withAgent(headers: Record<string, string> | undefined, agent: string | undefined): Record<string, string> | undefined {
  const a = agent?.trim();
  if (!a || agentOf(headers) !== null) return headers;
  return { ...(headers ?? {}), "User-Agent": a };
}

/**
 * True when a small window is left to the page's players though Samsung's own is chosen. On some TVs that one draws over
 * the whole screen only: its sound goes on, the window stays black, and it says the picture is there (#5312, and again
 * on Tizen 6 once 2.9.24 let it into the window, #5817). A stream that asks for a User-Agent stays with it: no other
 * player can send one. What the TV's own page player shows there goes on over the whole screen and back, for as long as
 * the channel stays: with a player for each, every way there and back opened the stream again (#5880).
 */
export function pageInWindow(o: Pick<PlaybackOptions, "engine" | "small" | "userAgent">, headers: Record<string, string> | undefined, platform = detectPlatform()): boolean {
  return o.small === true && o.engine === "avplay" && platform === "tizen" && agentOf(withAgent(headers, o.userAgent)) === null;
}

export function usePlayback(
  video: { current: HTMLVideoElement | null },
  channel: Channel,
  o: PlaybackOptions,
  /** Copies of this channel to try, in order, when it does not open (see `pickMirrors`). */
  mirrors: readonly Channel[] = [],
) {
  const [state, setState] = useState<PlayState>(() => (o.takes && canTake(channel.url) ? "playing" : "loading"));
  const [engine, setEngine] = useState<string | null>(null);
  /** The channel [state] and [engine] speak of: at the first draw of the next one they are still the last one's. */
  const about = useRef(channel.url);
  const [paused, setPaused] = useState(false);
  const [attempt, setAttempt] = useState(0);
  /** The app is behind another screen: nothing is held open (see [watchAway] below). */
  const [away, setAway] = useState(false);
  /** Closes the running stream now, without waiting for the next draw. */
  const closeNow = useRef<(() => void) | null>(null);
  const [tracks, setTracks] = useState<Tracks>(NO_TRACKS);
  // 0 = the channel itself, n = the n-th copy.
  // Kept with the channel it belongs to: the next channel must not open its own n-th copy first.
  const [hopped, setHopped] = useState({ url: channel.url, n: 0 });
  const hop = hopped.url === channel.url ? hopped.n : 0;
  const source0 = hop > 0 ? mirrors[hop - 1] ?? channel : channel;
  // A pause outlives the move into the window and back: opened on the other player, the picture would play on.
  const inWindow = useRef(false);
  if (!paused) inWindow.current = pageInWindow(o, source0.headers);
  /** Samsung's own is chosen, yet a window is the page's: then only a picture of the TV's page player is handed over. */
  const split = pageInWindow({ ...o, small: true }, source0.headers);
  /** The engine that plays now: what it knows of the stream goes to the info (Android StreamFacts). */
  const playingEngine = useRef<PlayerEngine | null>(null);
  /** The channel that came from the window, or was shown in one: it stays with the player it plays on. */
  const stays = useRef<string | null>(null);
  if (split && (o.takes && canTake(channel.url) || o.keeps && about.current === channel.url && playingEngine.current?.id === "native")) stays.current = channel.url;
  else if (stays.current !== channel.url) stays.current = null; // another channel: the chosen player's turn again
  const byPage = inWindow.current || split && (o.takes || o.keeps) === true && stays.current === channel.url;
  if (o.takes) want(channel.url);
  const restarts = useRef(0);
  /** The players that only said they play this address (falseStart, sound with no picture): the others open it first. */
  const refusedBy = useRef<{ url: string; ids: string[] }>({ url: "", ids: [] });
  /** Paused by the viewer: the check for a stream opened but left standing must not play it on. */
  const held = useRef(false);
  /** The channel that has shown a picture since it was chosen, and how often it was brought back after giving up. */
  const played = useRef<{ url: string; back: number; on: string } | null>(null);
  /** The running tune's deadline: set when a channel (or Retry) starts one, null once a picture came or with no budget. */
  const tune = useRef<{ url: string; deadline: number | null } | null>(null);
  /** How far a recording has played: opened again (a freeze, Retry, another player), it goes on from there. */
  const place = useRef<{ url: string; at: number } | null>(null);
  /** Played on after a pause: the stream that went meanwhile is opened again at once. */
  const playOn = useRef<(() => void) | null>(null);
  const pausedPlace = useRef(new PausePlace()).current;
  const lostPlace = useRef(o.onLostPlace);
  lostPlace.current = o.onLostPlace;
  const trackSource = useRef<TrackSource | null>(null);
  /** Why the channel did not open, once known (Android ErrorInfo.reason, 2.5.2): the engines' words, else a probe. */
  const [reason, setReason] = useState<FailureReason | null>(null);
  const heightRef = useRef(o.maxHeight);
  heightRef.current = o.maxHeight;
  const keyRef = useRef(o.trackKey);
  keyRef.current = o.trackKey;
  // The preview and a tile name no key, but the sound picked for the channel is heard in them too: the same one as over the whole screen.
  const soundKey = useRef("");
  soundKey.current = o.trackKey ?? channelKey(channel);
  /** What chooses the sound of the stream that plays. */
  const sound = useRef<SoundChoice | null>(null);

  /** The screen itself goes, not only this stream. Set before the stream's own clean-up below: it is told by it. */
  const gone = useRef(false);
  const gives = useRef(false);
  gives.current = o.gives === true;
  /** An element that came over from another screen: the page's own tree does not know it, so it is taken off by hand. */
  const came = useRef<HTMLVideoElement | null>(null);
  /** The page's own element, whose place it has. */
  const home = useRef<HTMLVideoElement | null>(null);
  useEffect(() => { gone.current = false; return () => { gone.current = true; }; }, []);

  // Before the page is drawn, not after: the screens change, and between two draws the picture lay nowhere (#5696).
  useLayoutEffect(() => {
    about.current = channel.url;
    const own = video.current;
    if (!own || away) return;
    const over = o.takes ? take(channel.url, own, (id) => id !== "avplay" || !o.silent) : null;
    if (over) video.current = came.current = over.el;
    if (!came.current || over) home.current = own;
    // A TV that loses the picture when its element moves: it stands in one place under the page (state/underPicture.ts).
    if (!over && (o.gives || o.takes) && isUnder() && !lies(own) && home.current) {
      const was = came.current;
      video.current = came.current = under(home.current);
      was?.parentNode?.removeChild(was);
    }
    const el = video.current as HTMLVideoElement;
    /** On the https site a plain http stream is only allowed by its https twin; null everywhere else. */
    const twin = secureTwin(source0.url);
    const log = (line: string) => { if (o.log) console.info(`[player] ${line}`); };
    // Why an engine gave up goes to the console: the one line that tells a codec problem from a dead stream.
    // Only Samsung's own player sends it: elsewhere a set agent would only push the stream off the TV's decoder.
    const headers = withAgent(source0.headers, detectPlatform() === "tizen" || inDesktop() ? o.userAgent : undefined);
    const engines = defaultEngines({ preference: byPage ? "auto" : o.engine, agentFirst: agentOf(headers) !== null, hlsFirst: hlsFirstHere(), bufferSeconds: o.bufferSeconds, liveBehindSeconds: o.liveBehindSeconds, ...(o.maxHeight ? { maxHeight: o.maxHeight } : {}), ...(o.silent ? { silent: true } : {}), ...(OLD_TV && o.live ? { avStartSeconds: OLD_START_SECONDS } : {}) });
    // On "Auto" the player that opened this stream last time goes first (no wait for the others to give up).
    const auto = (o.engine ?? "auto") === "auto" && !o.liveBehindSeconds && !o.maxHeight;
    const asked = Date.now();
    const tries: Array<{ id: string; at: number }> = [];
    // Why the player changed, for the report: what each one before said, a timeout too.
    const fails: string[] = [];
    const refused = (): string[] => (refusedBy.current.url === source0.url ? refusedBy.current.ids : []);
    const refuse = (id: string) => { refusedBy.current = { url: source0.url, ids: [...refused(), id] }; };
    const inTurn = auto ? engineMemory.order(engines, source0.url, o.live === false) : engines;
    const ladder = new PlayerLadder(
      refused().reduce((list, id) => putLast(list, id), inTurn),
      { onFail: (f) => { fails.push(f.message); if (f.reason !== "timeout") said.push(f.message); console.warn(`[player] ${f.message}`); }, onTry: (id) => { tries.push({ id, at: Date.now() }); log(`'${source0.name}' trying ${id}`); } },
      { openTimeoutMs: twin ? Math.min(o.openTimeoutMs, TWIN_TIMEOUT_MS) : o.openTimeoutMs, probe: probeStream, playedOn: played.current?.url === channel.url ? played.current.on : undefined },
    );
    let alive = true;
    streamWarmer.cancel(source0.url);
    setState("loading");
    setEngine(null);
    setPaused(false);
    held.current = false;
    setTracks(NO_TRACKS);
    setReason(null);
    trackSource.current = null;
    playingEngine.current = null;
    // What each engine said when it gave up; the last words that name a reason are the error screen's. The ladder's
    // own open timeout is not one: it says the picture did not come in time, not that the network failed.
    const said: string[] = [];
    // The player gave up: the reason from what the engines said, else one short request to the address.
    const explain = () => {
      if (twin) { if (o.explain) leaveSecure(window); setReason("mixed"); return; }
      const known = said.map(classifyFailure).filter((r): r is FailureReason => r !== null).pop() ?? null;
      if (known) { setReason(known); return; }
      if (!o.explain || inDesktop()) return; // its player names the reason itself, and asking opens a second connection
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
    // True while it comes back so soon that the error screen is not worth showing.
    const comeBack = (): boolean => {
      const p = played.current;
      if (!o.live || !o.autoRestart || !p || p.url !== channel.url || p.back >= REVIVES) return false;
      const wait = reviveWait(p.back, said.some((x) => LIMIT_RX.test(x)));
      revive = setTimeout(() => {
        p.back++;
        log(`'${channel.name}' played before: trying again (${p.back} of ${REVIVES})`);
        tune.current = null;
        setHopped({ url: channel.url, n: 0 });
        setAttempt((n) => n + 1);
      }, wait);
      return p.back < QUICK_REVIVES;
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
      gaveUpOn = source0.url;
      if (comeBack()) { setState("loading"); return; }
      setState("failed");
      explain();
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
    let broken = false;
    let settled: ReturnType<typeof setTimeout> | undefined;
    const armStall = () => {
      if (broken) return;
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
    // The engine gave up on the stream it plays; once the buffer is played out there is nothing to wait for.
    let dead: string | null = null;
    const onWaiting = () => {
      clearTimeout(steady);
      if (!alive || held.current && dead) return; // it went while the picture was paused: opened again when it is played on
      if (!frozeAt && playingEngine.current) { frozeAt = Date.now(); streamWarmer.blame(source0.url); }
      setState("loading");
      if (dead) broke(dead); else armStall();
    };
    // The stream itself is over or broke while it played: a live channel whose provider closed the connection stood on
    // its last picture for good (nothing "waits" then), and so did any stream the TV's decoder gave up on.
    let openedAt = 0;
    const broke = (why: string, wait = brokeWait(restarts.current)) => {
      if (!alive || broken || !playingEngine.current) return;
      clearTimeout(steady);
      clearTimeout(stall);
      clearTimeout(settled);
      note("player", `${source0.url} ${why} on ${playingEngine.current.id}`);
      streamWarmer.blame(source0.url);
      if (!o.autoRestart || (o.live !== true && restarts.current >= BROKE_TRIES)) { giveUp(why); return; }
      broken = true;
      setState("loading");
      stall = setTimeout(() => {
        if (!alive) return;
        restarts.current++;
        log(`'${channel.name}' ${why} — opening it again`);
        setAttempt((n) => n + 1);
      }, wait);
    };
    // Over: Samsung's player leaves the element's own "ended" unset, and its clock stands for a good reason.
    let finished = false;
    const onEnded = () => { finished = true; if (o.live === true) broke("ended"); };
    const onError = () => {
      if (!el.error || !playingEngine.current) return;
      if (held.current) { dead = `failed (error ${el.error.code})`; return; } // opened again now, it would play on with nobody there
      // hls.js and mpegts.js put a decoder's failure right themselves; if they do not, the freeze is noticed.
      if (playingEngine.current.id !== "native") { onWaiting(); return; }
      const never = !refused().includes("native") && falseStart(Date.now() - openedAt, el.error.code, o.live === false);
      if (never) refuse("native");
      broke(`failed (error ${el.error.code})`, never ? 0 : undefined);
    };
    playOn.current = () => { if (alive && dead) broke(dead, 0); };
    let stopRepaint: () => void = () => undefined;
    /** The picture has been on the screen: here, or on the one it came from. */
    let stood = over !== null;
    const onPlaying = () => {
      broken = false;
      finished = false;
      clearTimeout(stall);
      if (!alive) return;
      const froze = frozeAt ? Math.round((Date.now() - frozeAt) / 1000) : 0;
      frozeAt = 0;
      if (froze >= 3) note("player", `${source0.url} froze ${froze}s on ${playingEngine.current?.id ?? "?"}`);
      standDown();
      setState("playing");
      clearTimeout(steady);
      steady = setTimeout(() => { restarts.current = 0; if (played.current) played.current.back = 0; }, STEADY_MS);
      // Samsung: the picture's plane is drawn again once it plays and for a while after (sound with no picture, #1730).
      stopRepaint();
      stopRepaint = repaintOpening(el, detectPlatform(), stood);
      stood = true;
    };
    // The place in a recording. Not while it is being opened again: the time counts from its start until it is wound.
    let resumeAt = o.live === false && place.current?.url === channel.url && place.current.at >= RESUME_FROM_S ? place.current.at : 0;
    let wound = resumeAt === 0;
    const onTime = () => {
      if (!alive || !wound || !playingEngine.current || !(el.currentTime > 0)) return;
      const back = held.current ? null : pausedPlace.look(el.currentTime, Date.now());
      if (back !== null) {
        note("player", `${source0.url} began again after a pause on ${playingEngine.current.id}: back to ${Math.round(back)}s`);
        resumeAt = back;
        wound = false;
        wind();
        return;
      }
      place.current = { url: channel.url, at: el.currentTime };
    };
    const onSeeking = () => pausedPlace.forget();
    pausedPlace.forget();
    const wind = () => {
      if (wound) return;
      const lost = () => { if (!alive) return; wound = true; lostPlace.current?.(resumeAt); };
      // A raw stream seeks only inside what has come. Told to go further, the element says it is there and stands
      // frozen, and each freeze opened the recording again. Samsung's own player leaves the element's ranges empty.
      const own = playingEngine.current?.id === "avplay";
      if (!own && !reaches(el.seekable, resumeAt)) { setTimeout(lost, 0); return; }
      try { el.currentTime = resumeAt; } catch { /* looked at below */ }
      setTimeout(() => {
        if (Math.abs(el.currentTime - resumeAt) > 30) lost(); else wound = true;
      }, 3000);
    };
    if (o.live === false) { el.addEventListener("timeupdate", onTime); el.addEventListener("seeking", onSeeking); }
    const picture = new PictureWatch();
    const watching = setInterval(() => {
      if (!alive || !playingEngine.current || broken || finished || el.ended || document.hidden) return;
      const seen = picture.look(el.currentTime, frozeAt > 0, el.paused);
      if (seen === "frozen") { log(`'${channel.name}' picture stands with no word from the player`); onWaiting(); } else if (seen === "moving") onPlaying();
    }, WATCH_MS);
    el.addEventListener("waiting", onWaiting);
    el.addEventListener("playing", onPlaying);
    el.addEventListener("ended", onEnded);
    el.addEventListener("error", onError);

    // The sound: the engine asks for it while it opens, so the wrong language is not heard first; the list is looked at
    // again once it plays, for a TV that names its tracks late or did not take the first word.
    const choice = () => { sound.current = new SoundChoice(itemPrefs.get(soundKey.current), soundWanted()); };
    choice();
    const nextSound = (list: TrackOption[], anew = false): TrackOption | null => {
      const pick = alive ? sound.current?.next(list, anew) ?? null : null;
      if (pick) log(`audio: '${pick.lang || pick.label}' → track ${pick.id}`);
      return pick;
    };
    // The tracks of the engine that plays; the remembered subtitles are applied once (TrackMemory).
    let unwatch: (() => void) | null = null;
    const recall = { subDone: false };
    let names: readonly TrackOption[] = [];
    const attach = (src: TrackSource) => {
      trackSource.current = src;
      const prefs = keyRef.current ? itemPrefs.get(keyRef.current) : null;
      const read = () => {
        if (!alive) return;
        let audio = namedBy(src.audio(), names);
        const pick = nextSound(audio);
        // The switch may tell of itself at once, and this runs inside of itself: the list is read after it.
        if (pick) { src.selectAudio(pick.id); audio = namedBy(src.audio(), names); }
        const subs = src.subtitles();
        if (!recall.subDone && subs.length > 0) {
          recall.subDone = true;
          const act = subtitleAction(subs, prefs?.sub);
          if (act.kind === "off") src.selectSubtitle(null);
          else if (act.kind === "select") src.selectSubtitle(act.track.id);
        }
        setTracks((cur) => (sameTracks(cur.audio, audio) && sameTracks(cur.subs, subs) ? cur : { audio, subs }));
      };
      const stopWatching = src.watch(read), stopSetting = onSoundSetting(() => { choice(); read(); });
      unwatch = () => { stopWatching(); stopSetting(); };
      read();
      if (o.nameTracks && playingEngine.current?.id === "native") {
        let looked = false;
        const look = () => {
          const audio = src.audio();
          if (!alive || looked || audio.length < 2) return;
          looked = true;
          if (audio.some((x) => x.label || x.lang)) return;
          fetchRenditions(source.url, headers).then((found) => { if (alive && found.audio.length === audio.length) { names = found.audio; read(); } }).catch(() => undefined);
        };
        // The TV's own service may name them a moment later: the playlist is asked only if it did not.
        const later = setTimeout(look, 2_500);
        const stop = unwatch;
        unwatch = () => { clearTimeout(later); stop(); };
      }
    };

    const source = { url: twin ?? source0.url, ...(headers ? { headers } : {}), ...(o.live === false ? { fromStart: true } : {}), live: o.live === true, sound: nextSound };
    const sinceLast = Date.now() - lastTuneAt;
    if (!over) lastTuneAt = Date.now(); // nothing is opened: the next channel need not wait for it
    const settle = zapSettle(sinceLast, detectPlatform() === "tizen");
    /** [e] plays: just opened, or come over from the screen before. */
    const plays = (e: PlayerEngine) => {
      if (!alive) return;
      log(`'${source0.name}' ${over ? "goes on" : "opened"} on ${e.id}`);
      const opened = openedAt = Date.now();
      if (o.live && !over) streamWarmer.opened(source0.url, opened - (tries[0]?.at ?? asked));
      if (opened - asked >= SLOW_OPEN_MS) note("player", `${source0.url} opened in ${openTimes(asked, tries, opened)}`);
      // The player changed, and why; Samsung's own is named each time (a hls.js channel opens on hls.js at every zap).
      const why = fails.length > 0 ? ` after ${fails.join(", ")}` : refused().length > 0 ? `, refused: ${refused().join(", ")}` : e.id === "avplay" ? ` at once (${auto && engines[0]?.id !== "avplay" ? "remembered" : o.engine})` : "";
      if (why && !over) note("player", `${source0.url} opened on ${e.id}${why}`);
      const remember = () => { if (auto) engineMemory.remember(source.url, e.id); };
      if (e.watchPicture) {
        // Refused already: every other player has had its turn, so it stays; it is not remembered.
        if (!refused().includes(e.id)) e.watchPicture((seen) => {
          if (!alive) return;
          if (seen) { remember(); return; }
          note("player", `${source0.url} sound without picture on ${e.id}: the next player`);
          refuse(e.id);
          broken = true;
          setState("loading");
          setAttempt((n) => n + 1);
        });
      } else if (e.id === "native") settled = setTimeout(remember, heldFor(o.live === false)); // it may still take its word back (falseStart)
      else remember();
      setEngine(e.id); setState("playing"); clearTimeout(stall); standDown();
      playingEngine.current = e;
      if (o.gives && (!split || e.id === "native")) runs(channel.url);
      e.onBroken = (why) => { if (!alive) return; dead = why; if (frozeAt && !held.current) broke(why); };
      wind();
      if (heightRef.current !== o.maxHeight) e.limitHeight?.(heightRef.current); // changed while it was opening
      if (played.current?.url !== channel.url) played.current = { url: channel.url, back: 0, on: e.id }; else played.current.on = e.id;
      // Opened but left standing (a Tizen archive of the programme on air, #2283): nobody paused it, so it plays.
      // What the element was doing goes in the journal, so a report shows it.
      setTimeout(() => {
        // Samsung's own player draws on its own plane: the page's element stays empty and "paused" by design.
        if (!alive || held.current || e.id === "avplay" || !el.paused || el.ended) return;
        note("player", `${source0.url} opened on ${e.id} but stood paused (ready ${el.readyState}, at ${Math.round(el.currentTime)}s): playing it`);
        void el.play()?.catch?.(() => undefined);
      }, OPENED_PAUSED_MS);
      const src = e.tracks?.() ?? null;
      if (src) attach(src);
    };
    let arrival: ReturnType<typeof setTimeout> | undefined;
    const start = over ? undefined : setTimeout(() => {
      armAlarm();
      ladder.play(el, source).then(
        plays,
        () => {
          if (!alive) return;
          clearTimeout(stall);
          if (outOfTime()) { giveUp(`no picture within ${Math.round((o.tuneBudgetMs ?? 0) / 1000)}s of tuning`); return; }
          if (hop < mirrors.length && !said.some((x) => BUSY_RX.test(x))) { log(`'${channel.name}' trying copy ${hop + 1} of ${mirrors.length}`); setHopped({ url: channel.url, n: hop + 1 }); } // the next copy, not an error screen yet
          else { log(`'${channel.name}' — no engine left`); note("player", `${source0.url} no engine left (${said.slice(-2).join(" | ")})`); alive = false; gaveUpOn = source0.url; if (!comeBack()) { setState("failed"); explain(); } }
        },
      );
    }, settle);
    if (over) {
      ladder.adopt(over.engine);
      over.engine.keepAhead?.(o.bufferSeconds); // the window keeps less than the full screen
      plays(over.engine);
      // A TV may let the picture go when its element moves: then the channel is opened as ever.
      const from = el.currentTime;
      // Drawing a long list may hold a slow TV for longer than that: a look that comes late says nothing yet.
      const look = () => {
        const due = Date.now() + ARRIVED_MS;
        arrival = setTimeout(() => {
          if (!alive || held.current) return;
          if (el.currentTime !== from) { cameThrough(o.small === true); return; }
          if (Date.now() - due > ARRIVED_LATE_MS) { look(); return; }
          lostOnTheWay(source0.url, over.engine.id, o.small === true);
          setAttempt((n) => n + 1);
        }, ARRIVED_MS);
      };
      look();
    }

    let closed = false;
    const close = () => {
      if (closed) return;
      closed = true;
      alive = false;
      const e = playingEngine.current;
      const mayGo = gone.current && gives.current && e !== null && !broken && !dead && !held.current && !frozeAt && (!split || e.id === "native");
      if (o.gives) runs(null);
      clearTimeout(start);
      clearTimeout(arrival);
      clearTimeout(stall);
      clearTimeout(steady);
      clearTimeout(alarm);
      clearTimeout(revive);
      clearTimeout(settled);
      clearInterval(watching);
      stopRepaint();
      unwatch?.();
      trackSource.current = null;
      playingEngine.current = null;
      gaveUpOn = null;
      el.removeEventListener("timeupdate", onTime);
      el.removeEventListener("seeking", onSeeking);
      el.removeEventListener("waiting", onWaiting);
      el.removeEventListener("playing", onPlaying);
      el.removeEventListener("ended", onEnded);
      el.removeEventListener("error", onError);
      // An element taken off the page says nothing: a Samsung's page stood open over the empty plane for up to half a
      // second, a flash in the small window at every channel (#5881). Looked at once the screen has changed, before it is drawn.
      const end = () => { ladder.stop(); releaseVideo(el); void Promise.resolve().then(pictureMoved); };
      if (mayGo && e) { e.onBroken = undefined; came.current = null; give({ url: channel.url, el, engine: e, close: end }); return; }
      end();
    };
    closeNow.current = close;
    return close;
  }, [source0.url, attempt, byPage ? "page" : o.engine, o.bufferSeconds, o.openTimeoutMs, o.autoRestart, o.liveBehindSeconds, o.tuneBudgetMs, o.userAgent, o.silent, away]);

  useEffect(() => () => { const el = came.current; came.current = null; el?.parentNode?.removeChild(el); }, []);

  // "Exit" on a TV only puts the app away: the channel went on taking the provider's one connection, and the viewer
  // who turned it on elsewhere was refused, or banned (#4588). A recording paused by the viewer stays as it is: it
  // loads nothing. In a browser a hidden tab is still listened to.
  const isLive = o.live;
  useEffect(() => {
    const tv = detectPlatform();
    if (isLive === undefined || (tv !== "tizen" && tv !== "webos")) return;
    const letGo = () => { closeNow.current?.(); };
    window.addEventListener(LEAVING, letGo);
    const stop = watchAway(() => { if (isLive || !held.current) { letGo(); setAway(true); } }, () => setAway(false), AWAY_MS);
    return () => { window.removeEventListener(LEAVING, letGo); stop(); };
  }, [isLive]);

  // The sound went to another tile: the picture's limit moves with it, the streams stay as they are.
  useEffect(() => { playingEngine.current?.limitHeight?.(o.maxHeight); }, [o.maxHeight]);

  // A new channel starts with a fresh allowance of restarts.
  useEffect(() => { restarts.current = 0; }, [channel.url]);

  /** [over]: a recording from its beginning, not from where it stood. */
  const retry = useCallback((over?: boolean) => { if (over === true) { playingEngine.current = null; place.current = null; } restarts.current = 0; tune.current = null; setHopped((h) => ({ ...h, n: 0 })); setAttempt((n) => n + 1); }, []);
  useEffect(() => (o.live ? watchWake(() => retry(), WAKE_SLEEP_MS) : undefined), [o.live, retry]);
  const togglePause = useCallback(() => {
    const el = video.current;
    if (!el) return;
    held.current = !el.paused;
    if (el.paused) pausedPlace.play(Date.now()); else pausedPlace.pause(el.currentTime);
    if (el.paused) { void el.play().catch(() => undefined); setPaused(false); playOn.current?.(); } else { el.pause(); setPaused(true); }
  }, []);

  // A pick in the dialog: applied now, and remembered for this item by its language (Android rememberAudioLang).
  const selectAudio = useCallback((t: TrackOption) => {
    sound.current?.byHand();
    trackSource.current?.selectAudio(t.id);
    const all = trackSource.current?.audio() ?? [], at = all.findIndex((x) => x.id === t.id);
    itemPrefs.rememberAudio(soundKey.current, t.lang, t.label, ...(at >= 0 ? [at, all.length] as const : []));
  }, []);
  const selectSubtitle = useCallback((t: TrackOption | null) => {
    trackSource.current?.selectSubtitle(t ? t.id : null);
    if (keyRef.current) itemPrefs.rememberSubtitle(keyRef.current, t ? t.lang : SUBTITLES_OFF);
  }, []);

  const facts = useCallback((): EngineFacts | null => playingEngine.current?.facts?.() ?? null, []);

  // "Playing" said of a channel only now being opened sent its playlist's second request out beside the first.
  const own = about.current === channel.url;
  return { state: own ? state : "loading" as PlayState, engine: own ? engine : null, paused, retry, togglePause, via: hop > 0 ? source0 : null, opening: source0, tracks, selectAudio, selectSubtitle, reason, facts };
}
