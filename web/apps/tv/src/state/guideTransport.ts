import { pictureCalm } from "./pictureCalm";
import { pageUrl } from "@skmate/player";

/** Hosts that refused a direct request (no CORS): from then on they go straight through the proxy. */
const needsProxy = new Set<string>();

const hostOf = (url: string) => { try { return new URL(url).host; } catch { return url; } };

/** Where our server tells an address ends (skmate_resolve on nutrok): it follows the redirects a TV's browser refuses. */
const RESOLVE_URL = "https://nutrokstore.xyz/skmate/tv/resolve";
/** Addresses already asked this run: the end they led to (null: the server knew none). */
const resolved = new Map<string, string | null>();

/**
 * Where [url] leads after its redirects, or null. Only the address is sent (never the file) and only after the TV itself
 * failed to read it: a signpost address that redirects without CORS headers ("Failed to fetch" on a TV's browser). An
 * address with a login in it is never sent.
 */
export async function resolveEnd(url: string, fetchFn: typeof fetch = fetch): Promise<string | null> {
  if (resolved.has(url)) return resolved.get(url) ?? null;
  if (!/^https?:\/\/[^/?#@]+(?:[/?#]|$)/i.test(url)) return null; // no login (user:password@host) leaves the TV
  if (/[?&#;](?:[^=&#]*(?:user|login|pass|pwd|token|key|auth|secret|sign|session|sid)[^=&#]*)=/i.test(url)) return null; // nor an address whose query carries a secret
  let end: string | null = null;
  try {
    const ctl = typeof AbortController !== "undefined" ? new AbortController() : null;
    const timer = setTimeout(() => ctl?.abort(), 15_000);
    try {
      const res = await fetchFn(RESOLVE_URL, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ url }), ...(ctl ? { signal: ctl.signal } : {}) });
      if (res.ok) { const j = (await res.json()) as { url?: unknown }; if (typeof j.url === "string" && j.url !== url && /^https?:\/\/[^/?#\s]+/i.test(j.url)) end = j.url; }
    } finally { clearTimeout(timer); }
  } catch { /* the server is not there: the first failure stands */ }
  resolved.set(url, end);
  return end;
}

/** Whether the engine heeds `cache: "no-store"` (Chromium 64). Below it the word is passed over in silence. */
const heedsNoStore = (): boolean => typeof Request === "function" && "cache" in Request.prototype;

/**
 * fetch for "Update now" on an engine that does not know `cache`: a server that dates its file and says nothing of
 * keeping it got the old copy back from the TV's own disk, for a tenth of the file's age. The address stays as it is (a
 * signed one breaks on a parameter it does not know): the request says "no-cache" itself, which the engine's cache obeys.
 * A web page must ask leave to say it, and a server that refuses is asked as before.
 */
async function anewFetch(url: string, init?: RequestInit): Promise<Response> {
  if (heedsNoStore()) return fetch(url, init);
  try { return await fetch(url, { ...init, headers: { ...(init?.headers as Record<string, string> | undefined), "Cache-Control": "no-cache" } }); } catch (e) {
    if (init?.signal?.aborted) throw e;
    return fetch(url, init);
  }
}

/**
 * Opens a guide or playlist address. A TV app usually reads any server directly; a browser only those that allow
 * it (many IPTV servers send no CORS headers). When a direct request fails and a proxy is known (the one in
 * settings, or the dev server's own), the address is asked through it, and the host is remembered so the next
 * request to that host does not try twice. [init] (an abort signal) goes along either way. [anew]: asked for by hand.
 */
export function guideOpener(proxy: string, follow = true, anew = false): (url: string, init?: RequestInit) => Promise<Response> {
  const get = anew ? anewFetch : (url: string, init?: RequestInit) => fetch(url, init);
  const via = proxy || (import.meta.env.DEV ? "/__proxy?url=" : "");
  // The dev server's own proxy is always there, so it is used first (a direct try would only log a CORS error).
  const first = !proxy && import.meta.env.DEV;
  return async (url, init) => {
    if (!/^https?:\/\//i.test(url)) return fetch(url, init); // a proxy only fetches web addresses
    const host = hostOf(url);
    if (via && (first || needsProxy.has(host))) return get(via + encodeURIComponent(url), init);
    const known = follow ? resolved.get(url) : null;
    try {
      return await get(pageUrl(known ?? url), init);
    } catch (e) {
      if (init?.signal?.aborted) throw e;
      // An address that is only a signpost (a redirect without CORS headers): ask our server where it ends, read it there.
      if (follow && !known) {
        const end = await resolveEnd(url);
        if (end && !init?.signal?.aborted) {
          try { return await fetch(pageUrl(end), init); } catch { /* the proxy, if there is one, then the first failure */ }
        }
      }
      if (!via) throw e;
      needsProxy.add(host);
      return fetch(via + encodeURIComponent(url), init);
    }
  };
}

/** A guide's server that sends nothing for this long is given up: the next source is read. */
export const GUIDE_STALL_MS = 45_000;
/** An engine that hands a file over whole says nothing on the way. */
const WHOLE_MS = 15 * 60_000;

/** What ends a request: the engine's own, or a stand-in the TV's fetch on XMLHttpRequest listens to (a download given up went on beside the next one). */
function stopper(): { signal: AbortSignal; abort: () => void } {
  if (typeof AbortController !== "undefined") return new AbortController();
  const heard: Array<() => void> = [];
  const signal = { aborted: false, addEventListener: (_: string, f: () => void) => { heard.push(f); } };
  return { signal: signal as unknown as AbortSignal, abort: () => { if (signal.aborted) return; signal.aborted = true; for (const f of heard) f(); } };
}

/**
 * [open] whose answer and every piece of its body come within [stallMs], or the download fails: a connection that hung
 * kept the guide busy for good, for every playlist, until the app was started again. [cancelled] (another playlist was
 * chosen) ends the wait at once too.
 */
export function guardedOpener(open: (url: string, init?: RequestInit) => Promise<Response>, cancelled: () => boolean, stallMs = GUIDE_STALL_MS, lookMs = 1000, method?: "HEAD"): (url: string) => Promise<Response> {
  return async (url) => {
    const ctl = stopper();
    const within = <T,>(job: Promise<T>, ms: number): Promise<T> => new Promise<T>((ok, no) => {
      const since = Date.now();
      const timer = setInterval(() => {
        const late = Date.now() - since >= ms;
        if (!late && !cancelled()) return;
        clearInterval(timer);
        try { ctl.abort(); } catch { /* ended already */ }
        no(new Error(late ? "no answer" : "cancelled"));
      }, lookMs);
      job.then((v) => { clearInterval(timer); ok(v); }, (e) => { clearInterval(timer); no(e); });
    });
    // Past the engine's disk cache: the guide is kept in our own database, and the file of 40 MB lay on the disk once more.
    const res = await within(open(url, { signal: ctl.signal, cache: "no-store", ...(method ? { method } : {}) }), stallMs);
    const body = res.body;
    // Only what the guide's reader asks of a response (stream.ts, offthread.ts).
    return {
      ok: res.ok, status: res.status, headers: res.headers,
      body: body ? {
        getReader: () => {
          const reader = body.getReader();
          const next = () => within(reader.read(), stallMs);
          return { read: () => { const calm = pictureCalm(); return calm ? calm.then(next) : next(); }, cancel: (why?: unknown) => reader.cancel(why) };
        },
      } : null,
      arrayBuffer: () => within(res.arrayBuffer(), WHOLE_MS),
    } as unknown as Response;
  };
}

/** What tells one copy of a guide's file from the next: its date and its mark. "" when the server says neither. */
export function stampOf(headers: Pick<Headers, "get"> | null | undefined): string {
  const of = (name: string) => { try { return headers?.get(name) ?? ""; } catch { return ""; } };
  const date = of("Last-Modified"), mark = of("ETag");
  return date || mark ? `${date}|${mark}` : "";
}

/** Playlists go the same way as guides: straight to the server, or through the proxy when the browser refuses. */
export const playlistOpener = (anew = false) => guideOpener("", false, anew) as typeof fetch; // a playlist address often carries the viewer's token: it is never sent to a server of ours
