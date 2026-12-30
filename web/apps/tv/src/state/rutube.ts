import { offlineNow } from "../platform/oldTv";
import { note } from "./journal";

/*
 * The same video on Rutube, from its studio's own channel there. YouTube is closed to a part of the viewers, in Russia
 * above all (#6335, #6405): then this one plays. The server names it in [KinoFilm.rt], in step with the film's videos;
 * a version that does not know the field passes it over.
 */
const PLACE = /^web:(https:\/\/rutube\.ru\/play\/embed\/([0-9a-f]{32})\/?(?:\?[\w=&%.-]*)?)$/;
/** YouTube's key, and the address of the same video in Rutube's player. */
const known = new Map<string, string>();

/** [rt] goes in step with [links]: a list of another length is somebody's mistake, and none of it is taken. */
export function knowRutube(links: readonly string[], rt: unknown): void {
  if (!Array.isArray(rt) || rt.length !== links.length) return;
  links.forEach((x, i) => {
    const m = typeof rt[i] === "string" ? PLACE.exec(rt[i] as string) : null;
    if (m && x.slice(0, 3) === "yt:") known.set(x.slice(3), m[1] as string);
  });
}
export const rutubeOf = (key: string): string | null => known.get(key) ?? null;

/** Rutube's own still of a video, where YouTube's picture server is closed too; null for any other picture. */
export function rutubeStill(url: string): string | null {
  const m = /^https:\/\/i\.ytimg\.com\/vi\/([\w-]{11})\//.exec(url), at = m && known.get(m[1] as string), id = at ? /[0-9a-f]{32}/.exec(at) : null;
  return id ? `https://rutube.ru/api/video/${id[0]}/thumbnail/?redirect=1` : null;
}

const KEY = "skmate.tubeClosed.v1";
/** YouTube is tried first again after a day: a VPN or another provider opens it. */
const KEEP_MS = 24 * 3_600_000;
let until: number | null = null;
/** YouTube did not answer here within a day. */
export function tubeClosed(now: number = Date.now()): boolean {
  if (until === null) { try { until = Number(localStorage.getItem(KEY)) || 0; } catch { until = 0; } }
  return now < until && until <= now + KEEP_MS; // a clock set back does not keep it for years
}
export function setTubeClosed(on: boolean, now: number = Date.now()): void {
  if (tubeClosed(now) === on) return;
  until = on ? now + KEEP_MS : 0;
  try { if (on) localStorage.setItem(KEY, String(until)); else localStorage.removeItem(KEY); } catch { /* holds for this run */ }
  note("tube", on ? "youtube does not answer here" : "youtube answers again");
}
/** What to play a clip with, one after another: the same video on Rutube goes first where YouTube is closed. */
export function playersOf(clip: string, now: number = Date.now()): string[] {
  const other = /^https?:/.test(clip) ? null : rutubeOf(clip);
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
export function forgetRutube(): void { until = null; known.clear(); }
