import { m3uStart, m3uStep } from "@skmate/core";
import { readGuide } from "@skmate/epg";
import { secureTwin } from "@skmate/player";

export type FetchFailure = "network" | "http" | "invalid" | "empty" | "timeout" | "cors";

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

/** True when at least one channel can be read from it. A provider in trouble answers with the first line of a list and nothing under it. */
export function hasChannels(text: string): boolean {
  const any = (part: string): boolean => { const st = m3uStart(part); while (!m3uStep(st, () => st.channels.length > 0) && st.channels.length === 0); return st.channels.length > 0; };
  return any(text.slice(0, 65_536)) || (text.length > 65_536 && any(text));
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

const GZ_RX = /\.gz(?:[?#]|$)/i;

/** A playlist kept as gzip (`.m3u.gz`), as Android takes it; bytes that are not packed are read as they are. */
async function unpacked(bytes: Uint8Array): Promise<string> {
  let text = "";
  const whole = { body: null, arrayBuffer: () => Promise.resolve(bytes.buffer) } as unknown as Response;
  try { await readGuide(whole, (t) => { text += t; }); } catch { throw new PlaylistError("invalid"); }
  return text;
}

/** An engine that hands a file over whole says nothing on the way: it is waited for this many times longer. */
const WHOLE = 6;

/**
 * The text at [url]. Given up when nothing came for [silentMs], not when the whole took longer: a megabyte on a slow line
 * is no refusal while it keeps coming (#4692). The wait ends by itself also where there is no AbortController (Chromium
 * below 66, where a silent server held the list for ever).
 */
async function readText(url: string, fetchFn: typeof fetch, silentMs: number): Promise<string> {
  const ctl = typeof AbortController !== "undefined" ? new AbortController() : null;
  const alive = <T,>(job: Promise<T>, ms: number): Promise<T> => new Promise<T>((ok, no) => {
    const timer = setTimeout(() => { no(new PlaylistError("timeout", `nothing for ${Math.round(ms / 1000)} s`)); try { ctl?.abort(); } catch { /* ended */ } }, ms);
    job.then((v) => { clearTimeout(timer); ok(v); }, (e) => { clearTimeout(timer); no(e); });
  });
  // Past the engine's disk cache: our own packed copy is kept (bigPut), a second one only takes the TV's room.
  const res = await alive(fetchFn(url, { cache: "no-store", ...(ctl ? { signal: ctl.signal } : {}) }), silentMs);
  if (!res.ok) throw new PlaylistError("http", String(res.status));
  let text = "";
  if (!res.body || typeof res.body.getReader !== "function" || typeof TextDecoder === "undefined") {
    // Handed over whole, a packed list is told by its address alone: read as text its bytes are lost.
    text = GZ_RX.test(url) ? await unpacked(new Uint8Array(await alive(res.arrayBuffer(), silentMs * WHOLE))) : await alive(res.text(), silentMs * WHOLE);
  }
  else {
    const reader = res.body.getReader();
    const decoder = new TextDecoder("utf-8");
    let packed: Uint8Array[] | null = null, first = true;
    for (;;) {
      const { done, value } = await alive(reader.read(), silentMs);
      if (done) break;
      if (!value) continue;
      if (first && value[0] === 0x1f && value[1] === 0x8b) packed = [];
      first = false;
      if (packed) packed.push(value); else text += decoder.decode(value, { stream: true });
    }
    if (packed) {
      const all = new Uint8Array(packed.reduce((n, b) => n + b.length, 0));
      let at = 0;
      for (const b of packed) { all.set(b, at); at += b.length; }
      text = await unpacked(all);
    } else text += decoder.decode();
  }
  return checked(text);
}

/** A list with a channel in it: an error page or an empty list must never take the place of the kept one. */
function checked(text: string): string {
  if (!looksLikeM3U(text)) throw new PlaylistError("invalid");
  if (!hasChannels(text)) throw new PlaylistError("empty");
  return text;
}

/** Our own server's address over plain HTTP, or null: it serves the same list there, and no login is in it. A provider's never goes that way. */
export function plainOwn(url: string): string | null {
  if (typeof location !== "undefined" && location.protocol === "https:") return null; // a secure page may not ask it
  return /^https:\/\/nutrokstore\.xyz\/skmate\//i.test(url) ? url.replace(/^https:/i, "http:") : null;
}

async function fetchPlaylistInner(url: string, fetchFn: typeof fetch = fetch, timeoutMs = FETCH_TIMEOUT_MS, proxy: string = PLAYLIST_PROXY): Promise<string> {
  // skmate.uz opened over https may not ask an http address at all: the same one is asked over https, as the player does.
  const twin = secureTwin(url);
  if (twin) {
    try { return await readText(twin, fetchFn, timeoutMs); } catch (e) {
      if (e instanceof PlaylistError && (e.kind === "http" || e.kind === "invalid" || e.kind === "empty")) throw e;
      if (proxy) return viaProxy(url, proxy, fetchFn, timeoutMs, e);
      throw new PlaylistError("cors", String(e));
    }
  }
  try {
    return await readText(url, fetchFn, timeoutMs);
  } catch (e) {
    const failed = !(e instanceof PlaylistError) || e.kind === "timeout" || (e.kind === "http" && Number(e.message.replace(/\D/g, "")) >= 500);
    const plain = failed ? plainOwn(url) : null;
    if (plain) { try { return await readText(plain, fetchFn, timeoutMs); } catch { /* the first failure stands */ } }
    if (e instanceof PlaylistError) throw e;
    // A blocked cross-origin request and a dead server look the same to a page. A "no-cors" request tells them apart:
    // it cannot be read, but it succeeds when the server is there, so then the server only refuses the browser.
    if (await reachable(url, fetchFn)) {
      // The server is there and only refuses the browser: the same address once more through the proxy, if there is one.
      if (proxy && onWebPage() && /^https?:/i.test(url)) return viaProxy(url, proxy, fetchFn, timeoutMs, e);
      throw new PlaylistError("cors", String(e));
    }
    throw new PlaylistError("network", String(e));
  }
}

/** The playlist through the proxy; its refusal is the same "cors" the viewer would have seen without it. */
async function viaProxy(url: string, proxy: string, fetchFn: typeof fetch, timeoutMs: number, first: unknown): Promise<string> {
  const ctl = typeof AbortController !== "undefined" ? new AbortController() : null;
  const timer = setTimeout(() => ctl?.abort(), timeoutMs);
  try {
    const res = await fetchFn(`${proxy}?url=${encodeURIComponent(url)}`, ctl ? { signal: ctl.signal } : undefined);
    if (!res.ok) throw new PlaylistError(res.status === 403 || res.status === 404 ? "http" : "cors", String(res.status));
    return checked(await res.text());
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
import { packText, unpackText } from "@skmate/epg";
import { fileDrop, filePut, fileRead, filesDrop, SHORT_GUIDE } from "./localFiles";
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
  try { localStorage.removeItem(scoped(CACHE + id + STALE)); } catch { /* storage off */ }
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

const STALE = ".stale";
/** The last list read could not be kept: the copy before it stands for a start without the network, and the link is read all the same. */
export function cacheStale(id: string): boolean {
  try { return localStorage.getItem(scoped(CACHE + id + STALE)) !== null; } catch { return false; }
}

/** The kept copy is older than the last list read: the newer one did not fit. */
export function cacheOld(id: string): boolean {
  try { return localStorage.getItem(scoped(CACHE + id + ".old")) !== null; } catch { return false; }
}

const BIG = "cache:";
const MAX_BIG_CHARS = 16_000_000;
/** The packed copy may take this share of the free room: the guide and the app's own updates need the rest. */
const BIG_SHARE = 0.25;
/** Where the engine does not tell its room (Chromium 53): up to this, the packed copy of some 20 000 channels. */
const BIG_UNTOLD_BYTES = 1_500_000;

/** A playlist too long for localStorage, kept in IndexedDB: it opened from the network at every start (10 000 channels and more). */
async function bigPut(id: string, text: string): Promise<void> {
  try {
    const e = await navigator.storage?.estimate?.();
    const most = e && typeof e.quota === "number" ? (e.quota - (e.usage ?? 0)) * BIG_SHARE : BIG_UNTOLD_BYTES;
    if (text.length > (OLD_TV ? MAX_BIG_CHARS / 4 : MAX_BIG_CHARS)) throw new Error("too long");
    const packed = await packText(text);
    if (packed.length > most) throw new Error("no room");
    await filePut(BIG + id, packed);
  } catch {
    // The copy before it stays: without the network the last list that worked is shown, not an empty screen (#4692).
    try { localStorage.setItem(scoped(CACHE + id + STALE), "1"); } catch { /* storage full */ }
  }
}

/** The copy [bigPut] kept, or null. */
export function bigGet(id: string): Promise<string | null> {
  return fileRead(BIG + id).then((v) => (v instanceof Uint8Array ? unpackText(v) : typeof v === "string" ? v : null)).catch(() => null);
}

/** Settings › clear cache: the long lists go too. */
export function bigDropAll(): Promise<void> { return filesDrop(BIG).then(() => filesDrop(SHORT_GUIDE)); }

export function cacheDrop(id: string): void {
  try { for (const end of ["", ".at", ".old", STALE]) localStorage.removeItem(scoped(CACHE + id + end)); } catch { /* nothing to drop */ }
  void fileDrop(BIG + id).catch(() => undefined);
  void fileDrop(SHORT_GUIDE + id).catch(() => undefined);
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
