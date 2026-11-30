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

export function installFetch(w: Window & { fetch?: unknown } = window): void {
  if (typeof w.fetch === "function") return;
  (w as unknown as { fetch: unknown }).fetch = (input: string | { url: string }, init: Init = {}) => new Promise((resolve, reject) => {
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
