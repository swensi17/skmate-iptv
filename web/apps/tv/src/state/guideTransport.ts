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

/**
 * Opens a guide or playlist address. A TV app usually reads any server directly; a browser only those that allow
 * it (many IPTV servers send no CORS headers). When a direct request fails and a proxy is known (the one in
 * settings, or the dev server's own), the address is asked through it, and the host is remembered so the next
 * request to that host does not try twice. [init] (an abort signal) goes along either way.
 */
export function guideOpener(proxy: string, follow = true): (url: string, init?: RequestInit) => Promise<Response> {
  const via = proxy || (import.meta.env.DEV ? "/__proxy?url=" : "");
  // The dev server's own proxy is always there, so it is used first (a direct try would only log a CORS error).
  const first = !proxy && import.meta.env.DEV;
  return async (url, init) => {
    if (!/^https?:\/\//i.test(url)) return fetch(url, init); // a proxy only fetches web addresses
    const host = hostOf(url);
    if (via && (first || needsProxy.has(host))) return fetch(via + encodeURIComponent(url), init);
    const known = follow ? resolved.get(url) : null;
    try {
      return await fetch(known ?? url, init);
    } catch (e) {
      if (init?.signal?.aborted) throw e;
      // An address that is only a signpost (a redirect without CORS headers): ask our server where it ends, read it there.
      if (follow && !known) {
        const end = await resolveEnd(url);
        if (end && !init?.signal?.aborted) {
          try { return await fetch(end, init); } catch { /* the proxy, if there is one, then the first failure */ }
        }
      }
      if (!via) throw e;
      needsProxy.add(host);
      return fetch(via + encodeURIComponent(url), init);
    }
  };
}

/** Playlists go the same way as guides: straight to the server, or through the proxy when the browser refuses. */
export const playlistOpener = (proxy = "") => guideOpener(proxy, false) as typeof fetch; // a playlist address often carries the viewer's token: it is never sent to a server of ours
