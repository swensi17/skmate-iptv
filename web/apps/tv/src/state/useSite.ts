import type { RefObject } from "preact";
import { useEffect, useRef, useState } from "preact/hooks";
import { spareOf, siteUrl, talkOf } from "../views/clips";
import { TRAILER_PAGE, trailerDirect } from "./filmExtras";
import { siteSound } from "./siteSound";
import { offlineNow } from "../platform/oldTv";
import { note } from "./journal";
import { playersOf, setRutubeHere, watchTube } from "./rutube";
import { afterStop } from "./siteStop";
import type { PlayState, Tracks } from "./usePlayback";

/*
 * A film on YouTube, Rutube or Vimeo as an engine of the film player: the site's own player stands in a frame under our
 * controls, and the page's (empty) <video> speaks for it, as it does for Samsung's player. So the timeline, the keys,
 * the sleep timer, the next episode and the place kept are the film player's own.
 */

const HOST = "https://www.youtube-nocookie.com";
/** A film that has not begun by then is not coming. */
const START_MS = 25_000;
/** Not begun by then, the sound may be what is refused: it begins without it, and the sound comes back with the picture (siteSound.ts). */
const QUIET_MS = 3_500;
/** "Playing" is said before the picture is there: the time must run. A site that tells no time is believed after this. */
const RUNS_MS = 8_000;
/** The player still says the old place for a moment after a step. */
const SEEN_MS = 500;
const NONE: Tracks = { audio: [], subs: [] };

/** The address of YouTube's player for [key]: its own, or our page around it for an installed package. */
export function tubeUrl(key: string, direct: boolean, origin: string): string {
  const ask = "autoplay=1&controls=0&playsinline=1&rel=0&iv_load_policy=3&disablekb=1&fs=0&enablejsapi=1";
  return direct ? `${HOST}/embed/${key}?${ask}&origin=${encodeURIComponent(origin)}` : `${TRAILER_PAGE}?v=${key}`;
}
export const frameUrl = (clip: string): string => (/^https?:/.test(clip) ? siteUrl(clip) : tubeUrl(clip, trailerDirect(), location.origin));

export interface Site {
  src: string;
  /** How much taller than the picture the frame is, above and below. */
  spare: number;
  /** Counts the openings: a new one is a new frame. */
  n: number;
  frame: RefObject<HTMLIFrameElement>;
  loaded: () => void;
  /** How far the opening has come, 0 to 1. */
  come: number;
  /** The site's advertisement is on: nothing of ours stands over it. */
  ad: boolean;
  muted: boolean;
  /** The TV gives the sound only after a press. */
  waits: boolean;
  setMuted: (on: boolean) => void;
  speeds: boolean;
  /** It did not open because YouTube is closed here. */
  closed: boolean;
}

export function useSite(video: RefObject<HTMLVideoElement>, address: string) {
  const [players, setPlayers] = useState(() => playersOf(address));
  const [turn, setTurn] = useState(0);
  const [closed, setClosed] = useState(false);
  const clip = players[turn] ?? address;
  const frame = useRef<HTMLIFrameElement>(null);
  const talk = talkOf(clip)!;
  const [n, setN] = useState(0);
  /** Cut off in the middle, the film has been opened anew once. */
  const again = useRef(false);
  const [state, setState] = useState<PlayState>("loading");
  const [paused, setPaused] = useState(false);
  const [come, setCome] = useState(.06);
  const [ad, setAd] = useState(false);
  const [{ muted, waits }, showSound] = useState({ muted: false, waits: false });
  const sound = useRef<ReturnType<typeof siteSound> | null>(null);
  const say = (o: object) => frame.current?.contentWindow?.postMessage(JSON.stringify(o), "*");
  const nearer = (to: number | "more") => setCome((c) => (to === "more" ? c + (.96 - c) * .15 : Math.max(c, to)));

  useEffect(() => {
    const el = video.current;
    if (!el) return;
    setState("loading"); setPaused(false); setClosed(false); setCome(.06); setAd(false); showSound({ muted: false, waits: false });
    const s = { at: 0, length: 0, paused: false, seeked: 0, rate: 1, said: 0, words: false };
    let on = false, heard = false, over = false, spoke = false;
    const voice = sound.current = siteSound({ loud: () => say(talk.loud), hush: () => say(talk.hush), play: () => say(talk.play), show: (m, w) => showSound({ muted: m, waits: w }) });
    const tell = (name: string) => { if (!over) el.dispatchEvent(new Event(name)); };
    const own = (name: string, d: PropertyDescriptor) => { try { Object.defineProperty(el, name, { configurable: true, ...d }); } catch { /* a locked element */ } };
    own("currentTime", { get: () => s.at, set: (t: number) => { s.at = Math.max(0, t); s.seeked = Date.now(); say(talk.seek(s.at)); } });
    own("duration", { get: () => (s.length > 0 ? s.length : Infinity) });
    own("paused", { get: () => s.paused });
    own("ended", { get: () => false });
    own("readyState", { get: () => (on ? 4 : 0) });
    own("videoWidth", { get: () => 1280 });
    own("videoHeight", { get: () => 720 });
    own("play", { value: () => { s.paused = false; say(talk.play); return Promise.resolve(); } });
    own("pause", { value: () => { s.paused = true; say(talk.pause); } });
    if (talk.rate) own("playbackRate", { get: () => s.rate, set: (v: number) => { s.rate = v; say(talk.rate!(v)); } });

    const start = () => {
      if (on || over) return;
      on = true;
      clearTimeout(late); clearTimeout(mute); clearTimeout(runs);
      tube?.played();
      if (onRutube) setRutubeHere(true);
      setCome(1);
      setState("playing");
      tell("loadedmetadata"); tell("playing"); tell("timeupdate");
      voice.begin();
    };
    let runs: ReturnType<typeof setTimeout> | undefined;
    /** The next player takes the film from the place reached; none is left: it did not open. */
    const fail = (shut = false) => { if (over) return; if (turn + 1 < players.length) setTurn(turn + 1); else { setClosed(shut); setState("failed"); } };
    const onRutube = /^https:\/\/rutube\.ru\//.test(clip);
    /** The player stopped by itself: at its end, or cut off in the middle. */
    const stopped = (said: boolean, at: number, why: unknown) => {
      if (over || (said && !on)) return;
      const to = afterStop({ begun: on, said, at, length: s.length, again: again.current, more: turn + 1 < players.length });
      if (to === "ended") { tell("ended"); return; }
      if (on) note("tube", `${onRutube ? "rutube" : "video"} cut off at ${Math.round(at)} of ${Math.round(s.length)} s (${said ? "end" : `error ${String(why ?? "")}`}): ${to}`);
      if (to === "again") { again.current = true; setN((x) => x + 1); } else fail();
    };
    const tube = /^https?:/.test(clip) ? null : watchTube(turn + 1 < players.length, `${HOST}/favicon.ico?${Date.now()}`, fail);
    const late = setTimeout(() => { if (heard || tube?.late()) return; if (onRutube && !spoke && !offlineNow()) setRutubeHere(false); fail(); }, START_MS);
    const mute = setTimeout(() => { if (!heard) voice.late(); }, QUIET_MS);
    const hear = (e: MessageEvent) => {
      if (over || !frame.current || e.source !== frame.current.contentWindow || typeof e.data !== "string") return;
      let d: any;
      try { d = JSON.parse(e.data); } catch { return; }
      spoke = true;
      if (d && d.event) tube?.spoke();
      if (d && (d.type === "player:ready" || d.event === "ready")) { for (const x of talk.hello) say(x); say(talk.play); }
      const info = talk.hear(d ?? {});
      if (info.step && !on) nearer(info.step);
      if (info.state === "error") { clearTimeout(late); clearTimeout(mute); stopped(false, s.at, typeof d.info === "number" ? d.info : ""); return; }
      if (info.quiet !== undefined) voice.heard(info.quiet);
      if (info.state === "ad" || info.state === "on") { if (info.state === "ad") { heard = true; clearTimeout(late); clearTimeout(mute); } setAd(info.state === "ad"); return; }
      if (info.length) s.length = info.length;
      if (info.state === "play") {
        voice.goesOn();
        if (!heard) { heard = true; clearTimeout(late); clearTimeout(mute); runs = setTimeout(start, RUNS_MS); }
        if (!s.words) { s.words = true; for (const x of talk.begun) say(x); }
        if (s.paused) { s.paused = false; tell("play"); }
        setPaused(false);
      } else if (info.state === "pause") {
        s.words = false;
        for (const x of talk.begun) say(x);
        const stop = () => { if (over) return; s.paused = true; setPaused(true); tell("pause"); };
        if (on && (s.paused || !voice.stopped(stop))) stop();
      } else if (info.state === "end") { s.words = false; stopped(true, Math.max(info.at ?? 0, s.at), ""); return; }
      if (typeof info.at === "number" && Date.now() - s.seeked > SEEN_MS) {
        const ran = info.at > s.at + .02;
        s.at = info.at;
        if (heard && ran) start();
        if (on && Date.now() - s.said > 400) { s.said = Date.now(); tell("timeupdate"); }
      }
    };
    window.addEventListener("message", hear);
    // The sound's own button answers its press itself.
    const press = (e: Event) => {
      const at = (e.type === "keydown" ? document.activeElement : e.target) as HTMLElement | null;
      if (!at?.closest?.('[data-focus="vod-mute"]')) voice.pressed();
    };
    window.addEventListener("keydown", press, true);
    window.addEventListener("mousedown", press, true);
    // Hidden, the film waits.
    const look = () => { if (document.hidden && on && !s.paused) el.pause(); };
    document.addEventListener("visibilitychange", look);
    return () => {
      over = true;
      clearTimeout(late); clearTimeout(mute); clearTimeout(runs); tube?.stop();
      voice.end();
      window.removeEventListener("message", hear);
      window.removeEventListener("keydown", press, true);
      window.removeEventListener("mousedown", press, true);
      document.removeEventListener("visibilitychange", look);
      for (const k of ["currentTime", "duration", "paused", "ended", "readyState", "videoWidth", "videoHeight", "play", "pause", "playbackRate"]) { try { delete (el as unknown as Record<string, unknown>)[k]; } catch { /* locked */ } }
    };
  }, [clip, n]);

  const site: Site = {
    src: frameUrl(clip), spare: spareOf(clip), n: n * 2 + turn, frame, come, ad, muted, waits, speeds: !!talk.rate, closed,
    loaded: () => { nearer(.2); for (const x of talk.hello) say(x); },
    setMuted: (off) => sound.current?.set(off),
  };
  return {
    state, engine: state === "playing" ? "site" : null, paused, reason: null, tracks: NONE, site,
    retry: () => { again.current = false; setPlayers(playersOf(address)); setTurn(0); setN((x) => x + 1); },
    togglePause: () => { const el = video.current; if (!el) return; if (el.paused) { void el.play(); setPaused(false); } else { el.pause(); setPaused(true); } },
    selectAudio: () => undefined, selectSubtitle: () => undefined,
  };
}
