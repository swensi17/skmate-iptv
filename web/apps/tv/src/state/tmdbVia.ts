import { useEffect, useState } from "preact/hooks";
import { mayLackLetsEncrypt } from "../platform/fetchXhr";
import { note } from "./journal";
import { rutubeStill, tubeClosed } from "./rutube";

/*
 * The way to TMDB. Its picture server (and for some its search) is closed to a part of the viewers: a provider's DNS
 * answers 127.0.0.1 for it, in Russia above all (#4269, #4367). Then the same pictures come through SkMate's own server,
 * which keeps them on its disk. The straight way always goes first: only those who need the server load it. With neither
 * the channel's logo stays, and Settings › Film posters says why.
 * Some providers close SkMate's server whole (#6335): the library's own pictures have a copy on skmate.uz, the third way.
 */

const PICTURES = "https://image.tmdb.org/t/p/";
const API = "https://api.themoviedb.org/3/";
const SERVER = "nutrokstore.xyz/skmate/tmdb/";
/** The copy keeps the library's pictures in w342 alone, given for any size, and the marks of the studios. */
const COPY = "skmate.uz/zal/", COPIED = `${COPY}p/w342/`;
const LOGO = /^https?:\/\/nutrokstore\.xyz\/skmate\/tv\/logo\/((?:kn|kino)-[\w-]+\.(?:png|jpg|webp))$/;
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
const scheme = (): string => (typeof navigator !== "undefined" && typeof location !== "undefined" && location.protocol !== "https:" && mayLackLetsEncrypt(navigator.userAgent) ? "http://" : "https://");
const server = (): string => scheme() + SERVER;

/** "copy": the pictures come from skmate.uz, "marks": the studios' marks do, "stills": YouTube's pictures from Rutube. */
type What = "pictures" | "search" | "copy" | "marks" | "stills";
const KEY: Record<What, string> = { pictures: "skmate.tmdbVia.v1", search: "skmate.tmdbSearchVia.v1", copy: "skmate.tmdbCopy.v1", marks: "skmate.kinoMarks.v1", stills: "skmate.tubeStills.v1" };
const until: Partial<Record<What, number>> = {};

/** Whether [what] goes another way first: the straight one failed within a day while that one answered. */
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
  note("tmdb", server ? `${what}: closed here, another way` : `${what}: straight again`);
}

/** The same picture on the server, from a TMDB address or the server's own; null for any other picture. */
export function serverPicture(url: string): string | null {
  const m = /^https?:\/\/(?:image\.tmdb\.org|media\.themoviedb\.org)\/t\/p\/([^/]+)\/([A-Za-z0-9]{8,64}\.(?:jpg|png))$/.exec(url);
  if (!m) return null;
  return `${server()}${SIZES.indexOf(m[1] as string) >= 0 ? m[1] : "w500"}/${m[2]}`;
}
/** The TMDB address of a picture asked from the server or from the copy; any other is left as it is. */
function straight(url: string): string {
  const i = url.indexOf(SERVER), c = url.indexOf(COPIED);
  return i > 0 ? PICTURES + url.slice(i + SERVER.length) : c > 0 ? `${PICTURES}w342/${url.slice(c + COPIED.length)}` : url;
}
const first = (way: string, ways: string[]): string[] => [way, ...ways.filter((x) => x !== way)];

/** The addresses to try for a picture, the likelier first. */
export function pictureWays(url: string, now: number = Date.now()): string[] {
  const mark = LOGO.exec(url);
  if (mark) { const copy = `${scheme()}${COPY}logo/${mark[1]}`; return viaServer("marks", now) ? [copy, url] : [url, copy]; }
  const still = rutubeStill(url);
  if (still) return tubeClosed(now) ? [still] : viaServer("stills", now) ? [still, url] : [url, still];
  const own = straight(url), other = serverPicture(own);
  if (!other) return [url];
  const copy = `${scheme()}${COPIED}${own.slice(own.lastIndexOf("/") + 1)}`;
  return first(viaServer("copy", now) ? copy : viaServer("pictures", now) ? other : own, [own, other, copy]);
}
/** The picture [url] came by [way] while the ways before it did not: the next ones go there at once. */
export function pictureCame(way: string, now: number = Date.now(), url: string = way): void {
  if (LOGO.test(url)) { remember("marks", way !== url, now); return; }
  if (rutubeStill(url)) { remember("stills", way !== url, now); return; }
  if (!serverPicture(straight(way))) return;
  remember("copy", way.indexOf(COPIED) > 0, now);
  remember("pictures", way.indexOf(SERVER) > 0, now);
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
/** Full, it lets go of the oldest one alone: all at once took the pictures off the page that were drawn already. */
function putWay(url: string, way: string): void {
  if (cameBy.size >= KEPT) { let oldest: string | null = null; cameBy.forEach((_, k) => { oldest ??= k; }); if (oldest !== null) cameBy.delete(oldest); }
  cameBy.set(url, way);
}

/** The address the picture [url] is known to come by; undefined for one of several ways that is not loaded yet. */
export function knownWay(url: string): string | undefined {
  const ways = pictureWays(url);
  return ways.length > 1 ? cameBy.get(url) : ways[0];
}

/** The picture [url] is drawn from [way]. */
export function cameAs(url: string, way: string): void {
  if (way === url || cameBy.has(url)) return;
  putWay(url, way);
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
  }, (way) => pictureCame(way, now, url)).then((r) => {
    asking.delete(url);
    if (!r) return null;
    putWay(url, r.way);
    return r.way;
  });
  asking.set(url, work);
  return work;
}

const ASKED = "data-tmdb-via";
/** Sends a picture of TMDB that does not come to its next address; false when it has nowhere else to go. */
export function otherWay(img: HTMLImageElement): boolean {
  const own = straight(img.src);
  if (!serverPicture(own)) return false;
  // An element is given another picture as the list moves: what was tried for the one before does not count.
  const file = own.slice(own.lastIndexOf("/") + 1), tried = (img.getAttribute(ASKED) ?? "").split(" ").filter((x) => x.indexOf(file) > 0).concat(img.src);
  const host = (x: string) => x.split("/")[2], been = tried.map(host);
  const next = pictureWays(own).filter((x) => been.indexOf(host(x)) < 0)[0];
  if (!next) return false;
  img.setAttribute(ASKED, tried.join(" "));
  img.src = next;
  return true;
}

/**
 * Any other picture on the page (a channel's logo): one of TMDB that does not load is asked from the server, before its own screen hears of the failure and draws letters instead.
 */
export function installPictureFallback(d: Document = document): void {
  d.addEventListener("error", (e) => {
    const img = e.target as HTMLImageElement | null;
    if (!img || img.tagName !== "IMG" || !/tmdb|themoviedb|zal\/p\//.test(img.src)) return;
    if (otherWay(img)) e.stopImmediatePropagation();
  }, true);
  d.addEventListener("load", (e) => {
    const img = e.target as HTMLImageElement | null;
    if (img && img.tagName === "IMG" && img.getAttribute(ASKED) && straight(img.src) !== img.src) pictureCame(img.src);
  }, true);
}
