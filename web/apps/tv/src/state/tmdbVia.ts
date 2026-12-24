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
const SEARCH = "https://api.themoviedb.org/3/search/";
const SERVER = "nutrokstore.xyz/skmate/tmdb/";
/** The sizes the server keeps; another one ("original", "w600_and_h900_bestv2" of a provider's list) is asked as w500. */
const SIZES = ["w92", "w154", "w185", "w300", "w342", "w500", "w780", "w1280"];
/** The straight way is tried again after a day: a VPN, another provider or DNS opens it. */
const KEEP_MS = 24 * 3_600_000;
/** A closed address may just hang: so long is waited before the next way. */
export const WAIT_MS = 7_000;
/** The first way of two waits less: with both hosts hanging a poster took 15 s, longer than anyone stays on a programme. */
export const FIRST_WAIT_MS = 3_500;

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

/** TMDB's search, [tail] = "movie?query=…": straight, else through the server. Null when neither answers. */
export async function searchTmdb(tail: string, now: number = Date.now()): Promise<Response | null> {
  const ways: Array<"straight" | "server"> = viaServer("search", now) ? ["server", "straight"] : ["straight", "server"];
  for (const way of ways) {
    const res = await inTime(way === ways[0] ? FIRST_WAIT_MS : WAIT_MS, fetch((way === "server" ? `${server()}3/search/` : SEARCH) + tail));
    // 403 and 451 are how a closed country is answered; any other status is TMDB's own word (a wrong key, the limit).
    // A page is no answer: the shop's own from a server without this one, or a provider's "closed" with a 200 (a TV app
    // is let read it), which was taken for TMDB's word and the server never asked.
    if (!res || res.status === 403 || res.status === 451 || res.status >= 500) continue;
    if (!/json/i.test(res.headers.get("content-type") ?? "")) continue;
    if (res.ok) remember("search", way === "server", now);
    return res;
  }
  return null;
}

function inTime(wait: number, work: Promise<Response>): Promise<Response | null> {
  return new Promise((done) => {
    const id = setTimeout(() => done(null), wait);
    work.then((r) => { clearTimeout(id); done(r); }, () => { clearTimeout(id); done(null); });
  });
}

/**
 * Every other picture on the page (the films and series of a playlist, a cinema channel's film): one of TMDB that does
 * not load is asked from the server, before its own screen hears of the failure and draws letters instead.
 */
export function installPictureFallback(d: Document = document): void {
  const asked = "data-tmdb-via";
  d.addEventListener("error", (e) => {
    const img = e.target as HTMLImageElement | null;
    if (!img || img.tagName !== "IMG" || !/tmdb|themoviedb/.test(img.src)) return;
    const other = serverPicture(img.src);
    if (!other) return;
    e.stopImmediatePropagation();
    img.setAttribute(asked, "1");
    img.src = other;
  }, true);
  d.addEventListener("load", (e) => {
    const img = e.target as HTMLImageElement | null;
    if (img && img.tagName === "IMG" && img.getAttribute(asked) && straight(img.src) !== img.src) pictureCame(img.src);
  }, true);
}
