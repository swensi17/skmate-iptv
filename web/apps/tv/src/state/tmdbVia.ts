import { useEffect, useState } from "preact/hooks";
import { mayLackLetsEncrypt } from "../platform/fetchXhr";
import { note } from "./journal";

/*
 * The way to TMDB. Its picture server (and for some its search) is closed to a part of the viewers: a provider's DNS
 * answers 127.0.0.1 for it, in Russia above all (#4269, #4367). Then the same pictures come through SkMate's own server,
 * which keeps them on its disk. The straight way always goes first: only those who need the server load it. With neither
 * the channel's logo stays, and Settings › Film posters says why.
 */

const PICTURES = "https://image.tmdb.org/t/p/";
const API = "https://api.themoviedb.org/3/";
const SERVER = "nutrokstore.xyz/skmate/tmdb/";
/** The sizes the server keeps; another one ("original", "w600_and_h900_bestv2" of a provider's list) is asked as w500. */
const SIZES = ["w92", "w154", "w185", "w300", "w342", "w500", "w780", "w1280"];
/** The straight way is tried again after a day: a VPN, another provider or DNS opens it. */
const KEEP_MS = 24 * 3_600_000;
/** A closed address may just hang: so long each way is waited for. */
export const WAIT_MS = 7_000;
/** The first way is silent this long: the second one starts beside it, and the one that answers first is taken. */
export const HEDGE_MS = 1_200;
/** The first way that has not answered by now is taken for closed, and the next pictures go the other way at once. */
export const CLOSED_MS = 3_500;

/** One try of a way: what it gave (null: nothing), and how to drop it (a hanging address holds a connection). */
interface Try<T> { came: Promise<T | null>; drop?: () => void }

/**
 * The first answer of [ways]. The next way starts when the one before failed, or has been silent for [HEDGE_MS]: an
 * address a provider closed often gives no error at all, and used to be waited for alone (#4939). [learned] hears that
 * a later way is the one that works, once the first has failed or been silent for [CLOSED_MS].
 */
export function firstOf<T>(ways: readonly string[], start: (way: string) => Try<T>, learned?: (way: string) => void): Promise<{ way: string; got: T } | null> {
  return new Promise((done) => {
    const out: boolean[] = [];
    let begun = 0, over = false, firstSilent = true;
    let drop: (() => void) | undefined;
    const begin = () => {
      const i = begun;
      if (over || i >= ways.length) return;
      begun++;
      const t = start(ways[i] as string);
      if (i === 0) drop = t.drop;
      const next = setTimeout(begin, HEDGE_MS);
      const give = setTimeout(() => end(null), WAIT_MS);
      const end = (got: T | null) => {
        clearTimeout(give);
        clearTimeout(next);
        if (i === 0) firstSilent = false;
        if (out[i] !== undefined) return;
        out[i] = got !== null;
        if (over) return;
        if (got === null) {
          if (begun < ways.length) begin();
          else if (out.length === ways.length && ways.every((_, n) => out[n] === false)) { over = true; done(null); }
          return;
        }
        over = true;
        done({ way: ways[i] as string, got });
        if (i === 0) return;
        if (out[0] === false) learned?.(ways[i] as string);
        else setTimeout(() => { if (firstSilent || out[0] === false) { learned?.(ways[i] as string); drop?.(); } }, Math.max(0, CLOSED_MS - HEDGE_MS));
      };
      t.came.then(end, () => end(null));
    };
    begin();
  });
}

/** A TV that may not know the server's certificate asks it over plain HTTP, as the update and the reports do. */
const server = (): string => (typeof navigator !== "undefined" && typeof location !== "undefined" && location.protocol !== "https:" && mayLackLetsEncrypt(navigator.userAgent) ? "http://" : "https://") + SERVER;

type What = "pictures" | "search";
const KEY: Record<What, string> = { pictures: "skmate.tmdbVia.v1", search: "skmate.tmdbSearchVia.v1" };
const until: Partial<Record<What, number>> = {};

/** Whether [what] goes through the server first: the straight way failed within a day while the server answered. */
export function viaServer(what: What, now: number = Date.now()): boolean {
  let at = until[what];
  if (at === undefined) {
    try { at = Number(localStorage.getItem(KEY[what])) || 0; } catch { at = 0; }
    until[what] = at;
  }
  return now < at && at <= now + KEEP_MS; // a clock set back does not keep it for years
}

function remember(what: What, server: boolean, now: number = Date.now()): void {
  if (viaServer(what, now) === server) return;
  until[what] = server ? now + KEEP_MS : 0;
  try { if (server) localStorage.setItem(KEY[what], String(until[what])); else localStorage.removeItem(KEY[what]); } catch { /* holds for this run */ }
  note("tmdb", server ? `${what}: closed here, through skmate` : `${what}: straight again`);
}

/** The same picture on the server, from a TMDB address or the server's own; null for any other picture. */
export function serverPicture(url: string): string | null {
  const m = /^https?:\/\/(?:image\.tmdb\.org|media\.themoviedb\.org)\/t\/p\/([^/]+)\/([A-Za-z0-9]{8,64}\.(?:jpg|png))$/.exec(url);
  if (!m) return null;
  return `${server()}${SIZES.indexOf(m[1] as string) >= 0 ? m[1] : "w500"}/${m[2]}`;
}
/** The TMDB address of a picture asked from the server; any other is left as it is. */
function straight(url: string): string {
  const i = url.indexOf(SERVER);
  return i > 0 ? PICTURES + url.slice(i + SERVER.length) : url;
}

/** The addresses to try for a picture, the likelier first. */
export function pictureWays(url: string, now: number = Date.now()): string[] {
  const own = straight(url);
  const other = serverPicture(own);
  if (!other) return [url];
  return viaServer("pictures", now) ? [other, own] : [own, other];
}
/** A picture came by [url] while the other ways before it did not: the next ones go there at once. */
export function pictureCame(url: string, now: number = Date.now()): void {
  if (straight(url) !== url) remember("pictures", true, now);
  else if (serverPicture(url)) remember("pictures", false, now);
}

/** Neither way gives a picture (told by tmdb.ts): Settings says so instead of an empty promise. */
let closed = false;
const watchers = new Set<(v: boolean) => void>();
export function setPostersClosed(v: boolean): void {
  if (closed === v) return;
  closed = v;
  watchers.forEach((f) => f(v));
}
export const postersClosed = (): boolean => closed;
/** The same for a screen; [check] looks once when it opens, so the line is true and not yesterday's. */
export function usePostersClosed(check?: () => void): boolean {
  const [v, setV] = useState(closed);
  useEffect(() => { watchers.add(setV); setV(closed); check?.(); return () => { watchers.delete(setV); }; }, []);
  return v;
}

/** TMDB's search, [tail] = "movie?query=…": straight or through the server. Null when neither answers. */
export const searchTmdb = (tail: string, now: number = Date.now()): Promise<Response | null> => askTmdb(`search/${tail}`, now);

/** Anything else of TMDB's API, [path] = "movie/550?…": the same two ways, and what one call learned holds for the next. */
export async function askTmdb(path: string, now: number = Date.now()): Promise<Response | null> {
  const own = API + path, other = `${server()}3/${path}`;
  const res = await firstOf(viaServer("search", now) ? [other, own] : [own, other], (way) => ({
    // 403 and 451 are how a closed country is answered; any other status is TMDB's own word (a wrong key, the limit).
    // A page is no answer: the shop's own from a server without this one, or a provider's "closed" with a 200 (a TV app
    // is let read it), which was taken for TMDB's word and the server never asked.
    came: fetch(way).then((r) => (r.status === 403 || r.status === 451 || r.status >= 500 || !/json/i.test(r.headers.get("content-type") ?? "") ? null : r)),
  }), (way) => remember("search", way === other, now));
  return res ? res.got : null;
}

/** Pictures asked now, and the address each one came by in this run. */
const asking = new Map<string, Promise<string | null>>();
const cameBy = new Map<string, string>();
const KEPT = 600;

/** The address the picture [url] is known to come by; undefined for a picture of TMDB not loaded yet. */
export function knownWay(url: string): string | undefined {
  return serverPicture(straight(url)) ? cameBy.get(url) : url;
}

/** Loads the picture [url] by the way that answers first; null when neither does. */
export function loadPicture(url: string, now: number = Date.now()): Promise<string | null> {
  const known = cameBy.get(url);
  if (known) return Promise.resolve(known);
  const running = asking.get(url);
  if (running) return running;
  const work = firstOf(pictureWays(url, now), (way) => {
    const img = new Image();
    return {
      came: new Promise<true | null>((done) => { img.onload = () => done(true); img.onerror = () => done(null); img.src = way; }),
      drop: () => { img.onload = img.onerror = null; img.src = ""; },
    };
  }, (way) => pictureCame(way, now)).then((r) => {
    asking.delete(url);
    if (!r) return null;
    if (cameBy.size >= KEPT) cameBy.clear();
    cameBy.set(url, r.way);
    return r.way;
  });
  asking.set(url, work);
  return work;
}

const ASKED = "data-tmdb-via";
/** Sends a picture of TMDB that does not come to SkMate's server; false when it has nowhere else to go. */
export function otherWay(img: HTMLImageElement): boolean {
  const other = serverPicture(img.src);
  if (!other) return false;
  img.setAttribute(ASKED, "1");
  img.src = other;
  return true;
}

/**
 * Any other picture on the page (a channel's logo): one of TMDB that does not load is asked from the server, before its own screen hears of the failure and draws letters instead.
 */
export function installPictureFallback(d: Document = document): void {
  d.addEventListener("error", (e) => {
    const img = e.target as HTMLImageElement | null;
    if (!img || img.tagName !== "IMG" || !/tmdb|themoviedb/.test(img.src)) return;
    if (otherWay(img)) e.stopImmediatePropagation();
  }, true);
  d.addEventListener("load", (e) => {
    const img = e.target as HTMLImageElement | null;
    if (img && img.tagName === "IMG" && img.getAttribute(ASKED) && straight(img.src) !== img.src) pictureCame(img.src);
  }, true);
}
