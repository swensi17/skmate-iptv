/*
 * fetch() for a browser that has none (Tizen 2.4, 2016): the part of it this app uses, on XMLHttpRequest. No streamed
 * body (`body` is null: the guide reader then takes the whole file), text / json / arrayBuffer, headers.get, ok and
 * status, AbortSignal. Installed only where fetch is missing.
 */
interface Init { method?: string; headers?: Record<string, string>; body?: string | null; signal?: { aborted: boolean; addEventListener?: (t: string, f: () => void) => void } | null }

function makeResponse(xhr: XMLHttpRequest, url: string) {
  const raw = xhr.response as ArrayBuffer | null;
  const bytes = raw ? new Uint8Array(raw) : new Uint8Array(0);
  const text = () => {
    if (typeof TextDecoder !== "undefined") return new TextDecoder("utf-8").decode(bytes);
    let s = "";
    for (let i = 0; i < bytes.length; i += 8192) s += String.fromCharCode.apply(null, Array.prototype.slice.call(bytes, i, i + 8192) as number[]);
    try { return decodeURIComponent(escape(s)); } catch { return s; }
  };
  return {
    ok: xhr.status >= 200 && xhr.status < 300, status: xhr.status, statusText: xhr.statusText, url: xhr.responseURL || url, body: null, redirected: false,
    headers: { get: (n: string) => xhr.getResponseHeader(n), has: (n: string) => xhr.getResponseHeader(n) !== null },
    text: () => Promise.resolve(text()),
    json: () => Promise.resolve(text()).then((t) => JSON.parse(t) as unknown),
    // The received buffer itself, not a copy: a guide is tens of megabytes.
    arrayBuffer: () => Promise.resolve(raw ?? new ArrayBuffer(0)),
    clone() { return this; },
  };
}

/** Hosts whose HTTPS failed on this TV: asked over plain HTTP at once from then on. */
const plainHosts = new Set<string>();
/** The host alone: no user:password@ (a provider's address may carry them), no port. */
const hostOf = (url: string): string => (/^https?:\/\/(?:[^/?#@]*@)?([^/?#:]+)/i.exec(url)?.[1] ?? "").toLowerCase();
/**
 * Only our own sites go down to plain HTTP: they serve the same files there (the playlist, the update, the code from the
 * phone), and the update is signed. A provider's server never does: its address carries the login and the password.
 */
const OWN = /(^|\.)(skmate\.uz|nutrokstore\.xyz)$/;
/** Told once per host (the journal), so a report shows it; set by main.tsx, kept out of this file's imports. */
let onPlainHttp: (host: string) => void = () => undefined;
export function setOnPlainHttp(f: (host: string) => void): void { onPlainHttp = f; }

/**
 * fetch() on XMLHttpRequest, with one more try over plain HTTP when HTTPS fails at the network level: a 2016 TV knows
 * none of Let's Encrypt's roots (ISRG X1, X2), so every HTTPS request to a site certified by it fails as "no network"
 * (the author's playlist, the code from the phone, the reports; Vladimir, Tizen 2.4). Only where fetch is missing,
 * i.e. on such TVs; an HTTP status (404, 500) is an answer and is not retried.
 */
export function installFetch(w: Window & { fetch?: unknown } = window): void {
  if (typeof w.fetch === "function") return;
  const once = xhrFetch;
  (w as unknown as { fetch: unknown }).fetch = (input: string | { url: string }, init: Init = {}) => {
    const url = typeof input === "string" ? input : input.url;
    const host = hostOf(url);
    const plain = (): string => url.replace(/^https:/i, "http:");
    if (/^https:/i.test(url) && plainHosts.has(host)) return once(plain(), init);
    return once(url, init).catch((e: unknown) => {
      if (!/^https:/i.test(url) || !OWN.test(host) || (e as { name?: string }).name === "AbortError" || init.signal?.aborted) throw e;
      return once(plain(), init).then((r) => {
        if (!plainHosts.has(host)) { plainHosts.add(host); try { onPlainHttp(host); } catch { /* no journal */ } }
        return r;
      });
    });
  };
}

function xhrFetch(input: string | { url: string }, init: Init = {}): Promise<ReturnType<typeof makeResponse>> {
  return new Promise((resolve, reject) => {
    const url = typeof input === "string" ? input : input.url;
    const xhr = new XMLHttpRequest();
    xhr.open(init.method || "GET", url, true);
    xhr.responseType = "arraybuffer";
    for (const k of Object.keys(init.headers || {})) xhr.setRequestHeader(k, (init.headers as Record<string, string>)[k] as string);
    const abortErr = () => { const e = new Error("The operation was aborted."); (e as Error & { name: string }).name = "AbortError"; return e; };
    if (init.signal) {
      if (init.signal.aborted) { reject(abortErr()); return; }
      init.signal.addEventListener?.("abort", () => { xhr.abort(); reject(abortErr()); });
    }
    xhr.onload = () => resolve(makeResponse(xhr, url));
    xhr.onerror = () => reject(new TypeError("Network request failed"));
    xhr.ontimeout = () => reject(new TypeError("Network request failed"));
    xhr.send(init.body ?? null);
  });
}
