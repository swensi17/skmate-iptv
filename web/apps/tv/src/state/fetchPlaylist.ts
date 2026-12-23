export type FetchFailure = "network" | "http" | "invalid" | "timeout" | "cors";

export class PlaylistError extends Error {
  constructor(readonly kind: FetchFailure, detail?: string) {
    super(detail ? `${kind}: ${detail}` : kind);
    this.name = "PlaylistError";
  }
}

export const FETCH_TIMEOUT_MS = 20_000;

/** True when the text looks like an M3U playlist and not an error page. */
export function looksLikeM3U(text: string): boolean {
  const head = text.replace(/^[\uFEFF\s]+/, "").slice(0, 4096);
  return head.startsWith("#EXTM3U") || head.includes("#EXTINF:");
}

/** True when the address answers at all, even if a page may not read the answer (the server sends no CORS header). */
async function reachable(url: string, fetchFn: typeof fetch): Promise<boolean> {
  if (typeof location === "undefined" || !/^https?:/i.test(url) || /^file:/i.test(location.protocol)) return false;
  try {
    const ctl = typeof AbortController !== "undefined" ? new AbortController() : null;
    const timer = setTimeout(() => ctl?.abort(), 8000);
    try { await fetchFn(url, { mode: "no-cors", ...(ctl ? { signal: ctl.signal } : {}) }); return true; } finally { clearTimeout(timer); }
  } catch { return false; }
}

/**
 * The playlist proxy's address (a Cloudflare Worker, web/proxy), empty when none is set. Used only on a web page, and only
 * after the provider itself was refused by the browser: the packaged TV apps never need it.
 */
export const PLAYLIST_PROXY: string = (import.meta as unknown as { env?: { VITE_PLAYLIST_PROXY?: string } }).env?.VITE_PLAYLIST_PROXY ?? "";

/** A web page (http/https), not a packaged TV app (file:, app:, widget: ...). */
function onWebPage(): boolean {
  return typeof location !== "undefined" && /^https?:$/.test(location.protocol);
}

async function fetchPlaylistInner(url: string, fetchFn: typeof fetch = fetch, timeoutMs = FETCH_TIMEOUT_MS, proxy: string = PLAYLIST_PROXY): Promise<string> {
  const ctl = typeof AbortController !== "undefined" ? new AbortController() : null;
  const timer = setTimeout(() => ctl?.abort(), timeoutMs);
  try {
    const res = await fetchFn(url, ctl ? { signal: ctl.signal } : undefined);
    if (!res.ok) throw new PlaylistError("http", String(res.status));
    const text = await res.text();
    if (!looksLikeM3U(text)) throw new PlaylistError("invalid");
    return text;
  } catch (e) {
    if (e instanceof PlaylistError) throw e;
    if (ctl?.signal.aborted) throw new PlaylistError("timeout", String(e));
    // A blocked cross-origin request and a dead server look the same to a page. A "no-cors" request tells them apart:
    // it cannot be read, but it succeeds when the server is there, so then the server only refuses the browser.
    if (await reachable(url, fetchFn)) {
      // The server is there and only refuses the browser: the same address once more through the proxy, if there is one.
      if (proxy && onWebPage() && /^https?:/i.test(url)) return viaProxy(url, proxy, fetchFn, timeoutMs, e);
      throw new PlaylistError("cors", String(e));
    }
    throw new PlaylistError("network", String(e));
  } finally {
    clearTimeout(timer);
  }
}

/** The playlist through the proxy; its refusal is the same "cors" the viewer would have seen without it. */
async function viaProxy(url: string, proxy: string, fetchFn: typeof fetch, timeoutMs: number, first: unknown): Promise<string> {
  const ctl = typeof AbortController !== "undefined" ? new AbortController() : null;
  const timer = setTimeout(() => ctl?.abort(), timeoutMs);
  try {
    const res = await fetchFn(`${proxy}?url=${encodeURIComponent(url)}`, ctl ? { signal: ctl.signal } : undefined);
    if (!res.ok) throw new PlaylistError(res.status === 403 || res.status === 404 ? "http" : "cors", String(res.status));
    const text = await res.text();
    if (!looksLikeM3U(text)) throw new PlaylistError("invalid");
    return text;
  } catch (e) {
    if (e instanceof PlaylistError) throw e;
    throw new PlaylistError("cors", String(first));
  } finally {
    clearTimeout(timer);
  }
}

import { OLD_TV } from "../platform/oldTv";
import { clearCaches } from "./backup";
import { note } from "./journal";
import { fileDrop, fileGet, filePut, filesDrop } from "./localFiles";
import { scoped } from "./scope";

const CACHE = "skmate.cache.";
const MAX_CACHE_CHARS = 2_000_000;

/** The last good copy, so the TV opens the list at once and without the network. A big playlist's is in [bigGet]. */
export function cacheGet(id: string): string | null {
  try { return localStorage.getItem(scoped(CACHE + id)); } catch { return null; }
}

const SPARE = "skmate.spare";
const SPARE_CHARS = 32_000;
/** Whether the small records still fit: the settings, and the update shell's note of the new build. */
export function hasSpare(store: Pick<Storage, "setItem" | "removeItem"> = localStorage): boolean {
  try { store.setItem(SPARE, new Array(SPARE_CHARS + 1).join("x")); store.removeItem(SPARE); return true; } catch { return false; }
}
/**
 * At start: copies of playlists that leave no room for them go. The shell of a package installed earlier could not write
 * down the build it had fetched, and the TV stayed on the old one for good.
 */
export function keepSpare(store: Pick<Storage, "length" | "key" | "removeItem" | "setItem"> = localStorage): void {
  if (hasSpare(store)) return;
  const n = clearCaches(store);
  if (n > 0) note("storage", `full, ${n} playlist copies let go`);
}

/** When the playlist was last read from its link (ms), 0 when never. */
export function cacheAt(id: string): number {
  try { return Number(localStorage.getItem(scoped(CACHE + id + ".at")) ?? 0) || 0; } catch { return 0; }
}

/** [unchanged]: the kept copy is this very text; only the time is written (megabytes are not written again at each start). */
export function cachePut(id: string, text: string, unchanged = false): void {
  try { localStorage.setItem(scoped(CACHE + id + ".at"), String(Date.now())); } catch { /* storage full */ }
  if (unchanged) return;
  let kept = false;
  try {
    if (text.length <= MAX_CACHE_CHARS) {
      localStorage.setItem(scoped(CACHE + id), text);
      kept = hasSpare();
      if (!kept) localStorage.removeItem(scoped(CACHE + id));
    }
  } catch { /* storage full */ }
  try {
    if (kept) { localStorage.removeItem(scoped(CACHE + id + ".old")); void fileDrop(BIG + id); return; }
    // The copy before this one is still there. It does for a start without the network, but it must not pass for the
    // list read just now: with an update "every 12 hours" it stood instead of the new one.
    if (localStorage.getItem(scoped(CACHE + id)) !== null) localStorage.setItem(scoped(CACHE + id + ".old"), "1");
  } catch { /* storage off */ }
  void bigPut(id, text);
}

/** The kept copy is older than the last list read: the newer one did not fit. */
export function cacheOld(id: string): boolean {
  try { return localStorage.getItem(scoped(CACHE + id + ".old")) !== null; } catch { return false; }
}

const BIG = "cache:";
const MAX_BIG_CHARS = 16_000_000;
/** Free room a big copy asks for: a TV that gives the app little keeps it for the guide. */
const BIG_FREE_BYTES = 100_000_000;

/** A playlist too long for localStorage, kept in IndexedDB: it opened from the network at every start (10 000 channels and more). */
async function bigPut(id: string, text: string): Promise<void> {
  try {
    const e = await navigator.storage?.estimate?.();
    const room = e && typeof e.quota === "number" ? e.quota - (e.usage ?? 0) : 0;
    if (OLD_TV || text.length > MAX_BIG_CHARS || room < BIG_FREE_BYTES) { await fileDrop(BIG + id); return; }
    await filePut(BIG + id, text);
  } catch { await fileDrop(BIG + id).catch(() => undefined); }
}

/** The copy [bigPut] kept, or null. */
export function bigGet(id: string): Promise<string | null> {
  if (OLD_TV) return Promise.resolve(null);
  return fileGet(BIG + id).catch(() => null);
}

/** Settings › clear cache: the long lists go too. */
export function bigDropAll(): Promise<void> { return filesDrop(BIG); }

export function cacheDrop(id: string): void {
  try { for (const end of ["", ".at", ".old"]) localStorage.removeItem(scoped(CACHE + id + end)); } catch { /* nothing to drop */ }
  void fileDrop(BIG + id).catch(() => undefined);
}

/** True when a list read at [at] is to be read again: [every] -1 at each start ([start]), 0 never by itself, else hours. */
export function playlistDue(every: number, at: number, now: number, start: boolean): boolean {
  return every === -1 ? start : every > 0 && now - at >= every * 3_600_000;
}

/** The playlist from its address; a failure is noted in the journal (the address cut to its host) and thrown on. */
export async function fetchPlaylist(url: string, fetchFn: typeof fetch = fetch, timeoutMs = FETCH_TIMEOUT_MS, proxy: string = PLAYLIST_PROXY): Promise<string> {
  try {
    return await fetchPlaylistInner(url, fetchFn, timeoutMs, proxy);
  } catch (e) {
    const err = e as { kind?: string; message?: string };
    note("playlist", `${url} ${err.kind ?? "error"} ${err.message ?? ""}`);
    throw e;
  }
}
