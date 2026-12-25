/*
 * fetch() for a browser that has none (Tizen 2.4, 2016): the part of it this app uses, on XMLHttpRequest. No streamed
 * body (`body` is null: the guide reader then takes the whole file), text / json / arrayBuffer, headers.get, ok and
 * status, AbortSignal. Installed only where fetch is missing.
 */
interface Init { method?: string; headers?: Record<string, string>; body?: string | null; signal?: { aborted: boolean; addEventListener?: (t: string, f: () => void) => void } | null }

function makeResponse(xhr: XMLHttpRequest, url: string, whole: Promise<ArrayBuffer | null>) {
  const text = (raw: ArrayBuffer | null) => {
    const bytes = raw ? new Uint8Array(raw) : new Uint8Array(0);
    if (typeof TextDecoder !== "undefined") return new TextDecoder("utf-8").decode(bytes);
    let s = "";
    for (let i = 0; i < bytes.length; i += 8192) s += String.fromCharCode.apply(null, Array.prototype.slice.call(bytes, i, i + 8192) as number[]);
    try { return decodeURIComponent(escape(s)); } catch { return s; }
  };
  return {
    ok: xhr.status >= 200 && xhr.status < 300, status: xhr.status, statusText: xhr.statusText, url: xhr.responseURL || url, body: null, redirected: false,
    headers: { get: (n: string) => xhr.getResponseHeader(n), has: (n: string) => xhr.getResponseHeader(n) !== null },
    text: () => whole.then(text),
    json: () => whole.then(text).then((t) => JSON.parse(t) as unknown),
    // The received buffer itself, not a copy: a guide is tens of megabytes.
    arrayBuffer: () => whole.then((raw) => raw ?? new ArrayBuffer(0)),
    clone() { return this; },
  };
}

/** Hosts whose HTTPS failed on this TV: asked over plain HTTP at once from then on. */
const plainHosts = new Set<string>();
/** The host alone: no user:password@ (a provider's address may carry them), no port. */
const hostOf = (url: string): string => (/^https?:\/\/(?:[^/?#@]*@)?([^/?#:]+)/i.exec(url)?.[1] ?? "").toLowerCase();
/**
 * Only our own sites go down to plain HTTP: they serve the same files there (the update, the code from the phone, the
 * reports), and the update is signed. A provider's server never does: its address carries the login and the password.
 */
const OWN = /(^|\.)(skmate\.uz|nutrokstore\.xyz)$/;
/** Told once per host (the journal), so a report shows it; set by main.tsx, kept out of this file's imports. */
let onPlainHttp: (host: string) => void = () => undefined;
export function setOnPlainHttp(f: (host: string) => void): void { onPlainHttp = f; }

/** fetch() on XMLHttpRequest, only where fetch is missing (Tizen 2.4). */
export function installFetch(w: Window & { fetch?: unknown } = window): void {
  if (typeof w.fetch === "function") return;
  (w as unknown as { fetch: unknown }).fetch = xhrFetch;
}

/** An engine that may not know Let's Encrypt's roots: Chromium below 80 (TVs of 2020 and before), or no Chromium at all. */
export function mayLackLetsEncrypt(ua: string): boolean {
  const m = /Chrome\/(\d+)/.exec(ua);
  return !m || Number(m[1]) < 80;
}

type AnyFetch = (input: string | { url: string }, init?: Init) => Promise<unknown>;

/**
 * One more try over plain HTTP when HTTPS to our own sites fails at the network level. A TV made before 2019 knows none
 * of Let's Encrypt's roots (ISRG X1, X2), so every HTTPS request to a site certified by it fails as "no network": the
 * update, the code from the phone, the reports (Vladimir, Tizen 2.4; an LG 50UK6300, webOS 4.3, whose
 * fetch is its own). On every TV, over whatever fetch it has; a TV that trusts the certificate never gets here. An HTTP
 * status (404, 500) is an answer and is not retried.
 */
export function installPlainFallback(w: Window & { fetch?: unknown } = window, plainFirst = false): void {
  if (typeof w.fetch !== "function") return;
  const native = w.fetch as AnyFetch;
  const once: AnyFetch = (u, i) => native.call(w, u, i);
  (w as unknown as { fetch: unknown }).fetch = (input: string | { url: string }, init: Init = {}) => {
    // A Request, a URL or a string: the first try is left exactly as asked.
    const url = typeof input === "string" ? input : (input as { url?: string }).url ?? String(input);
    const host = hostOf(url);
    const plain = (): string => url.replace(/^https:/i, "http:");
    if (/^https:/i.test(url) && plainHosts.has(host)) return once(plain(), init);
    // Tizen 2.4 (2016): the secure request to our own site is known to be refused there (or to hang until the page gives
    // up, which is no "refusal" to fall back on), so for a plain read (GET, no body, no token) the plain address goes first and the secure one stays the second try; anything sent out goes secure first.
    const readOnly = (!init.method || /^get$/i.test(init.method)) && !init.body && !init.headers?.Authorization;
    if (plainFirst && readOnly && /^https:/i.test(url) && OWN.test(host)) {
      return once(plain(), init).then((r) => {
        if (!plainHosts.has(host)) { plainHosts.add(host); try { onPlainHttp(host); } catch { /* no journal */ } }
        return r;
      }, (e: unknown) => {
        if ((e as { name?: string }).name === "AbortError" || init.signal?.aborted) throw e;
        return once(input, init);
      });
    }
    return once(input, init).catch((e: unknown) => {
      if (!/^https:/i.test(url) || !OWN.test(host) || (e as { name?: string }).name === "AbortError" || init.signal?.aborted) throw e;
      return once(plain(), init).then((r) => {
        if (!plainHosts.has(host)) { plainHosts.add(host); try { onPlainHttp(host); } catch { /* no journal */ } }
        return r;
      });
    });
  };
}

const SILENT_MS = 25_000;
/**
 * Answers as fetch does, once the headers are in; the file is waited for by text() and the like. It used to answer with
 * the whole file only, and who gives a server 20 or 45 s to answer (the playlist, the guide, the update) threw away every
 * file that took longer: on Tizen 2.4 a big guide never came in (Pavel, #4990).
 */
function xhrFetch(input: string | { url: string }, init: Init = {}): Promise<ReturnType<typeof makeResponse>> {
  return new Promise((resolve, refuse) => {
    let fill: (b: ArrayBuffer | null) => void = () => undefined;
    let broke: (e: Error) => void = () => undefined;
    const whole = new Promise<ArrayBuffer | null>((ok, no) => { fill = ok; broke = no; });
    whole.catch(() => undefined); // a body nobody reads
    const reject = (e: Error) => { broke(e); refuse(e); };
    const url = typeof input === "string" ? input : input.url;
    const xhr = new XMLHttpRequest();
    xhr.open(init.method || "GET", url, true);
    xhr.responseType = "arraybuffer";
    // Counted from the last byte: a playlist or a guide on a slow line went on for longer than this and was cut off.
    let silent: ReturnType<typeof setTimeout> | undefined;
    const heard = () => { clearTimeout(silent); silent = setTimeout(() => { xhr.abort(); reject(new TypeError("Network request failed")); }, SILENT_MS); };
    heard();
    xhr.onprogress = heard; // a dead connection ends as an error (the callers fall back), not as a wait without end
    for (const k of Object.keys(init.headers || {})) xhr.setRequestHeader(k, (init.headers as Record<string, string>)[k] as string);
    const abortErr = () => { const e = new Error("The operation was aborted."); (e as Error & { name: string }).name = "AbortError"; return e; };
    if (init.signal) {
      if (init.signal.aborted) { reject(abortErr()); return; }
      init.signal.addEventListener?.("abort", () => { clearTimeout(silent); xhr.abort(); reject(abortErr()); });
    }
    const answer = () => resolve(makeResponse(xhr, url, whole));
    xhr.onreadystatechange = () => { if (xhr.readyState === 2 && xhr.status > 0) answer(); };
    xhr.onload = () => { clearTimeout(silent); fill(xhr.response as ArrayBuffer | null); answer(); };
    xhr.onerror = () => { clearTimeout(silent); reject(new TypeError("Network request failed")); };
    xhr.send(init.body ?? null);
  });
}
