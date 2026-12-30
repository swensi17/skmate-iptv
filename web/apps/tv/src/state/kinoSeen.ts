import type { MutableRef } from "preact/hooks";
import { useEffect } from "preact/hooks";

/**
 * What the ten most watched are counted by: a film of the hall watched for five minutes is told to the server once a
 * day, by its id and nothing else. It never waits, never asks twice, and a server that is not there is not noticed.
 */
const ADDRESS = "https://nutrokstore.xyz/skmate/tv/kino/w/", MARK = "f:kino:", KEPT = "skmate.kinoSeen.v1";
const ENOUGH_S = 300, SHORT_S = 600, GIVE_UP_MS = 5_000, STEP_MS = 5_000;

/** The hall's id of a film or of a whole series; null for a channel's video, a trailer and the viewer's own playlist. */
export function hallId(item: object | undefined, trailer = false): string | null {
  const it = item as { id?: unknown; kino?: { w?: string } } | undefined;
  if (trailer || !it || typeof it.id !== "string" || it.id.slice(0, MARK.length) !== MARK) return null;
  const id = it.id.slice(MARK.length);
  return !id || it.kino?.w === "tube" || id.slice(0, 5) === "tube-" ? null : id;
}
/** How long is watched: five minutes, of what is shorter than ten a half. */
export const enough = (lengthS: number): number => (lengthS > 0 && lengthS < SHORT_S ? lengthS / 2 : ENOUGH_S);

const two = (n: number) => (n < 10 ? `0${n}` : String(n));
const dayOf = (d: Date) => `${d.getFullYear()}-${two(d.getMonth() + 1)}-${two(d.getDate())}`;
interface Told { day: string; ids: string[] }
let told: Told | null = null;
/** What was told today; yesterday's goes. */
function today(day: string): string[] {
  let had = told;
  if (!had) try { const x = JSON.parse(localStorage.getItem(KEPT) ?? "null") as Told | null; if (x && typeof x.day === "string" && Array.isArray(x.ids)) had = x; } catch { /* nothing kept */ }
  if (!had || had.day !== day) had = { day, ids: [] };
  told = had;
  return had.ids;
}

/** A picture's address is asked by every engine and from every page; there is no picture, so it ends as an error. */
function ping(id: string): void {
  if (import.meta.env.DEV || import.meta.env.MODE === "test") return;
  setTimeout(() => {
    try {
      const img = new Image(), end = () => { clearTimeout(timer); img.onload = img.onerror = null; };
      const timer = setTimeout(() => { end(); img.src = ""; }, GIVE_UP_MS);
      img.onload = img.onerror = end;
      img.referrerPolicy = "no-referrer";
      img.crossOrigin = "anonymous"; // without cookies
      img.src = ADDRESS + encodeURIComponent(id);
    } catch { /* not counted */ }
  }, 0);
}

const watched = new Map<string, number>();
/** [seconds] more of [id] were watched, of [lengthS] in all. True when it was told just now. */
export function creditSeen(id: string, seconds: number, lengthS: number, now = new Date(), send: (id: string) => void = ping): boolean {
  const ids = today(dayOf(now));
  if (ids.indexOf(id) >= 0) return false;
  const sum = (watched.get(id) ?? 0) + seconds;
  watched.set(id, sum);
  if (sum < enough(lengthS)) return false;
  watched.delete(id);
  ids.push(id);
  try { localStorage.setItem(KEPT, JSON.stringify(told)); } catch { /* for this run only */ }
  try { send(id); } catch { /* not counted */ }
  return true;
}

/** Seconds really watched since the last look: neither a pause nor a wait for the stream moves the picture. */
export const moved = (wallMs: number, was: number, at: number): number => (at - was > 0.2 ? Math.min(wallMs / 1000, (2 * STEP_MS) / 1000, at - was) : 0);

/** Counts while [on], the film has opened and no advertisement stands in it; a pause is told by the player itself. */
export function useSeen(video: MutableRef<HTMLVideoElement | null>, id: string | null, on: boolean): void {
  useEffect(() => {
    if (!id || !on) return;
    let at = video.current?.currentTime ?? 0, wall = Date.now();
    const look = () => {
      const el = video.current, now = Date.now();
      if (!el) return;
      const s = el.paused || document.hidden ? 0 : moved(now - wall, at, el.currentTime);
      at = el.currentTime; wall = now;
      if (s > 0) creditSeen(id, s, Number.isFinite(el.duration) ? el.duration : 0);
    };
    const timer = setInterval(look, STEP_MS);
    return () => clearInterval(timer);
  }, [id, on]);
}
