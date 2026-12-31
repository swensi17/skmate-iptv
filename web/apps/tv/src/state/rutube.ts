import { useEffect, useState } from "preact/hooks";
import { detectPlatform } from "../platform";
import { offlineNow } from "../platform/oldTv";
import { note } from "./journal";

/*
 * The same video on Rutube, from its studio's own channel there. YouTube is closed to a part of the viewers, in Russia
 * above all (#6335, #6405): then this one plays. The server names it in [KinoFilm.rt], in step with the film's videos;
 * a version that does not know the field passes it over.
 */
const PLACE = /^web:(https:\/\/rutube\.ru\/play\/embed\/([0-9a-f]{32})\/?(?:\?[\w=&%.-]*)?)$/;
/** YouTube's key, the address of the same video in Rutube's player, and its picture there. */
const known = new Map<string, { play: string; pic: string }>();

/** [rt] and the pictures [rp] go in step with [links]: a list of another length is somebody's mistake, and none of it is taken. */
export function knowRutube(links: readonly string[], rt: unknown, rp?: unknown): void {
  if (!Array.isArray(rt) || rt.length !== links.length) return;
  const pics: unknown[] = Array.isArray(rp) && rp.length === links.length ? rp : [];
  links.forEach((x, i) => {
    const m = typeof rt[i] === "string" ? PLACE.exec(rt[i] as string) : null;
    if (m && x.slice(0, 3) === "yt:") known.set(x.slice(3), { play: m[1] as string, pic: typeof pics[i] === "string" && /^https:\/\//.test(pics[i] as string) ? pics[i] as string : "" });
  });
}
export const rutubeOf = (key: string): string | null => known.get(key)?.play ?? null;

/** Rutube's own still of a video, where YouTube's picture server is closed too; null when it has none. */
export function rutubeStill(url: string): string | null {
  const m = /^https:\/\/i\.ytimg\.com\/vi\/([\w-]{11})\//.exec(url);
  return (m && known.get(m[1] as string)?.pic) || null;
}

const KEY = "skmate.tubeClosed.v1";
/** YouTube is tried first again after a day: a VPN or another provider opens it. */
const KEEP_MS = 24 * 3_600_000;
let until: number | null = null;
const heard = new Set<() => void>();
/** Tells when YouTube closes here or opens again. */
export function onTube(f: () => void): () => void { heard.add(f); return () => { heard.delete(f); }; }
/** YouTube did not answer here within a day. */
export function tubeClosed(now: number = Date.now()): boolean {
  if (until === null) { try { until = Number(localStorage.getItem(KEY)) || 0; } catch { until = 0; } }
  return now < until && until <= now + KEEP_MS; // a clock set back does not keep it for years
}
export function setTubeClosed(on: boolean, now: number = Date.now()): void {
  const was = tubeClosed(now);
  if (!on && !was) return;
  until = on ? now + KEEP_MS : 0;
  try { if (on) localStorage.setItem(KEY, String(until)); else localStorage.removeItem(KEY); } catch { /* holds for this run */ }
  if (was === on) return;
  heard.forEach((f) => f());
  note("tube", on ? "youtube does not answer here" : "youtube answers again");
}
/** The same for a screen. */
export function useTubeClosed(): boolean {
  const [on, set] = useState(tubeClosed);
  useEffect(() => { const f = () => set(tubeClosed()); f(); return onTube(f); }, []);
  return on;
}

/** YouTube's smallest picture is waited for this long, twice in a row. */
export const PROBE_MS = 4_000;
/** So often it is looked at; where it is closed oftener, a few bytes: a VPN may be switched on any minute. */
const LOOK_AGAIN_MS = 10 * 60_000, LOOK_CLOSED_MS = 60_000;
let lookedAt = 0, looking: Promise<void> | null = null;
const opens = (): Promise<boolean> => new Promise((done) => {
  const img = new Image(), end = (ok: boolean) => { clearTimeout(late); img.onload = img.onerror = null; done(ok); };
  const late = setTimeout(() => { end(false); img.src = ""; }, PROBE_MS);
  img.onload = () => end(true);
  img.onerror = () => end(false);
  img.src = `https://www.youtube.com/favicon.ico?${Date.now()}`;
});
/**
 * Whether YouTube opens for this viewer: neither the country nor the address is asked. One picture that came says "open"
 * at once; two in a row that did not say "closed", if [net] (the library's own list) answers meanwhile. Without the
 * internet the last answer stays.
 */
export function lookTube(net: () => Promise<unknown>, now: number = Date.now()): Promise<void> {
  if (looking) return looking;
  if (lookedAt && Math.abs(now - lookedAt) < (tubeClosed(now) ? LOOK_CLOSED_MS : LOOK_AGAIN_MS)) return Promise.resolve();
  lookedAt = now;
  looking = (async () => {
    if (await opens() || await opens()) { setTubeClosed(false); return; }
    if (offlineNow()) { lookedAt = 0; return; }
    try { await net(); } catch { lookedAt = 0; return; }
    setTubeClosed(true);
  })().then(() => { looking = null; }, () => { looking = null; });
  return looking;
}

/*
 * Rutube goes by the name of the browser: a TV (LG, Samsung, Media Station X on them) is given an old page of its player
 * that breaks as it opens. So on a TV its videos are shown nowhere, until its player answers there: once a day it is
 * opened out of sight and listened to. The computer and the phone are not asked about.
 */
const PLAYS = "skmate.rutubePlays.v1", DAY_MS = 24 * 3_600_000;
/** The player says it is ready within a few seconds; a slow TV is given this long. */
export const READY_MS = 20_000;
let told: { on: boolean; at: number } | null = null, asking: Promise<void> | null = null;
const onTv = (): boolean => typeof navigator !== "undefined" && detectPlatform(navigator.userAgent ?? "") !== "browser";
const answer = (): { on: boolean; at: number } => {
  if (!told) { try { const m = /^([01]):(\d+)$/.exec(localStorage.getItem(PLAYS) ?? ""); told = { on: m?.[1] === "1", at: Number(m?.[2] ?? 0) }; } catch { told = { on: false, at: 0 }; } }
  return told;
};
export const rutubeHere = (): boolean => !onTv() || answer().on;
export function setRutubeHere(on: boolean, now: number = Date.now()): void {
  if (!onTv()) return;
  const was = rutubeHere();
  told = { on, at: now };
  try { localStorage.setItem(PLAYS, `${on ? 1 : 0}:${now}`); } catch { /* holds for this run */ }
  if (was === on) return;
  heard.forEach((f) => f());
  note("tube", on ? "rutube plays on this tv" : "rutube does not play on this tv");
}
/** What tells of a viewer at the TV. */
const TOUCHES = ["keydown", "mousedown", "mousemove", "wheel", "touchstart"];
/** Opens [address] out of sight, without playing it, and waits for the player's own word. Null: given up, it stopped being [calm]. */
const ready = (address: string, calm: () => boolean): Promise<boolean | null> => new Promise((done) => {
  const f = document.createElement("iframe"), from = document.activeElement as HTMLElement | null;
  f.tabIndex = -1;
  f.setAttribute("aria-hidden", "true");
  f.setAttribute("data-unseen", ""); // not a picture that is on
  f.style.cssText = "position:fixed;left:-400px;top:0;width:320px;height:180px;border:0;opacity:0;pointer-events:none";
  // The remote's keys stay with the app whatever that page does.
  const back = () => { if (document.activeElement === f) { f.blur(); window.focus(); from?.focus?.(); } };
  const end = (ok: boolean | null) => { clearTimeout(late); clearInterval(watch); TOUCHES.forEach((k) => window.removeEventListener(k, stop, true)); window.removeEventListener("message", hear); window.removeEventListener("blur", away); back(); f.remove(); done(ok); };
  const away = () => { setTimeout(back, 0); };
  const hear = (e: MessageEvent) => {
    if (e.source !== f.contentWindow || typeof e.data !== "string") return;
    try { if ((JSON.parse(e.data) as { type?: string } | null)?.type === "player:ready") end(true); } catch { /* not the player's */ }
  };
  const late = setTimeout(() => end(false), READY_MS);
  // The page of that player takes seconds of a TV's one thread: at a press, or with a picture on, it goes at once.
  const stop = () => { if (!calm()) end(null); }, watch = setInterval(stop, 500);
  TOUCHES.forEach((k) => window.addEventListener(k, stop, true));
  window.addEventListener("message", hear);
  window.addEventListener("blur", away);
  f.src = address.split("?")[0] as string;
  document.body.appendChild(f);
});
/** Whether Rutube plays on this TV by now. [sample] gives one of its videos; without the internet ([net] fails) the last answer stays. */
export function lookRutube(sample: () => Promise<string | null>, net: () => Promise<unknown>, now: number = Date.now(), calm: () => boolean = () => true): Promise<void> {
  if (asking) return asking;
  if (!onTv() || Math.abs(now - answer().at) < DAY_MS) return Promise.resolve();
  asking = (async () => {
    const address = await sample();
    if (!address || !calm()) return;
    const on = await ready(address, calm);
    if (on === null) return;
    if (!on) { if (offlineNow()) return; await net(); }
    setRutubeHere(on, now);
  })().then(() => { asking = null; }, () => { asking = null; });
  return asking;
}
/** So long after the start, and after the last press, the TV is taken for left alone. */
export const CALM_MS = 60_000;
/** An answer that did not come (no internet) is asked for again after this. */
const ASK_AGAIN_MS = 3_600_000;
/** No answer for so long, and the quiet minute is waited for no more: there may never be one. */
const LATE_MS = 2 * DAY_MS;
/** Then this long after the last press will do: the player was just closed, the screen behind it is drawn. */
export const LATE_QUIET_MS = 3_000;
/**
 * Has [ask] look at Rutube while the TV is left alone: nothing plays ([busy]) and nobody presses anything. One given up
 * for a press or a picture is asked for again as soon as it is quiet, any other within an hour. Two days without an
 * answer, and it is asked for as soon as no picture is on, right after the player is closed; presses do not stop it.
 */
export function whenCalm(ask: (calm: () => boolean) => Promise<void>, busy: () => boolean): () => void {
  const began = Date.now();
  let touched = began, next = 0;
  const touch = () => { touched = Date.now(); };
  const quiet = (ms: number) => Math.abs(Date.now() - touched) >= ms;
  const calm = () => !busy() && quiet(CALM_MS);
  const late = () => Math.abs(Date.now() - answer().at) >= LATE_MS && Math.abs(Date.now() - began) >= CALM_MS && quiet(LATE_QUIET_MS) && !busy();
  TOUCHES.forEach((k) => window.addEventListener(k, touch, true));
  const timer = setInterval(() => {
    if (Date.now() < next) return;
    const still = calm();
    if (!still && !late()) return;
    next = Date.now() + ASK_AGAIN_MS;
    void ask(still ? calm : () => !busy()).then(() => { if (still && !calm()) next = 0; });
  }, 5_000);
  return () => { clearInterval(timer); TOUCHES.forEach((k) => window.removeEventListener(k, touch, true)); };
}
/** A picture is on: a channel or a film, the small window of the channels screen too, whichever player draws it. */
export function pictureOn(): boolean {
  if (document.querySelector('object[type="application/avplayer"], iframe:not([data-unseen])')) return true;
  return Array.from(document.querySelectorAll("video")).some((v) => !v.paused && !v.ended);
}
/** What of the two sites plays here, in one mark: another one, and what was made for the last is out of date. */
export const sitesHere = (): string => `${tubeClosed() ? 0 : 1}${rutubeHere() ? 1 : 0}`;
/** The same for a screen. */
export function useSitesHere(): string {
  const [way, set] = useState(sitesHere);
  useEffect(() => { const f = () => set(sitesHere()); f(); return onTube(f); }, []);
  return way;
}

/** What to play a clip with, one after another: the same video on Rutube goes first where YouTube is closed. */
export function playersOf(clip: string, now: number = Date.now()): string[] {
  const other = /^https?:/.test(clip) || !rutubeHere() ? null : rutubeOf(clip);
  return !other ? [clip] : tubeClosed(now) ? [other, clip] : [clip, other];
}

/** YouTube's player says something at once, long before the film: silent by then, it is closed here. */
export const ANSWER_MS = 8_000;
/** So silent, its address itself is looked at: an error says "closed" before the time is up. */
const LOOK_MS = 2_500;
export interface TubeWatch { spoke: () => void; played: () => void; /** Nothing came of it in all of its time; true: it had not said a word, and that is told. */ late: () => boolean; stop: () => void }
/**
 * Listens to YouTube's player as it opens: any word of it, a refusal of this very video too, means YouTube is open.
 * [other]: the video has another player. Without one a slow TV is given all of its time, unless the address does not
 * open either. [shut] is told once that YouTube is closed; without the internet nothing is remembered.
 */
export function watchTube(other: boolean, address: string, shut: (closed: boolean) => void): TubeWatch {
  let over = false, opens = false;
  const probe = new Image();
  const stop = () => { over = true; clearTimeout(answer); clearTimeout(look); probe.onload = probe.onerror = null; };
  const close = () => { if (over) return; stop(); const on = !offlineNow(); if (on) setTubeClosed(true); shut(on); };
  const answer = setTimeout(() => { if (other || !opens) close(); }, ANSWER_MS);
  const look = setTimeout(() => { probe.onload = () => { opens = true; }; probe.onerror = close; probe.src = address; }, LOOK_MS);
  return { spoke: stop, stop, played: () => { stop(); setTubeClosed(false); }, late: () => { if (over) return false; close(); return true; } };
}

/** For tests: as after a start. */
export function forgetRutube(): void { until = null; known.clear(); lookedAt = 0; looking = null; told = null; asking = null; }
