/*
 * The Android app runs inside Capacitor with CapacitorHttp switched on: it replaces the page's fetch and XMLHttpRequest by
 * calls to Java, so every manifest and every media segment of hls.js is copied through the bridge (as base64) and costs
 * the page's one thread time that the touch screen needs. This loader gives hls.js the WebView's own, unpatched network
 * stack for the addresses that allow it, and falls back to hls.js' usual loader (the bridge) for the rest:
 *  - a host that fails the direct way (a server without CORS headers, https with a certificate the old WebView does not
 *    know: Let's Encrypt on Android 5.1) is remembered, and every later request to it goes the bridge's way at once;
 *  - a source that needs request headers (the bridge can set the ones a page may not) always goes the bridge's way;
 *  - an answer with an HTTP error status is an answer: it is reported, not retried through the bridge.
 */
import type { Loader, LoaderCallbacks, LoaderConfiguration, LoaderContext, LoaderStats } from "hls.js";

type LoaderCtor = new (config: unknown) => Loader<LoaderContext>;

/** Hosts that did not work the direct way, for the life of the page. */
export class BridgeHosts {
  private readonly hosts = new Set<string>();
  static hostOf(url: string): string {
    const m = /^[a-z][a-z0-9+.-]*:\/\/([^/?#]+)/i.exec(url);
    return m ? (m[1] as string).toLowerCase() : "";
  }
  has(url: string): boolean { return this.hosts.has(BridgeHosts.hostOf(url)); }
  add(url: string): void { const h = BridgeHosts.hostOf(url); if (h) this.hosts.add(h); }
}

export interface DirectOptions {
  /** The WebView's own fetch (Capacitor keeps it as window.CapacitorWebFetch); absent: no direct loading. */
  fetch: typeof fetch | null;
  /** The headers the source needs: with any, the bridge does the loading. */
  headers: Record<string, string> | undefined;
  hosts: BridgeHosts;
}

/**
 * Capacitor sends a request through its own address (`http://localhost/_capacitor_http_interceptor_?u=<the real one>`) and the
 * response of the bridge reports that address as its own. hls.js resolves a manifest's relative segment names against it,
 * so a channel with relative names (`stream-1.ts`) asked `http://localhost/stream-1.ts` and never played. The real address is
 * taken back out.
 */
export function realUrl(url: string): string {
  const m = /\/_capacitor_http_interceptor_\?(?:[^#]*&)?u=([^&#]+)/.exec(url);
  if (!m) return url;
  try { return decodeURIComponent(m[1] as string); } catch { return url; }
}

/** The unpatched fetch of the page: Capacitor's own copy, else none (a plain browser needs no bridge). */
export function webViewFetch(win: unknown = typeof window === "undefined" ? undefined : window): typeof fetch | null {
  const f = (win as { CapacitorWebFetch?: typeof fetch } | undefined)?.CapacitorWebFetch;
  return typeof f === "function" ? f.bind(win) : null;
}

const now = (): number => (typeof performance !== "undefined" ? performance.now() : Date.now());

/** A loader class for hls.js: direct where it works, [Fallback] (hls.js' default loader) where it does not. */
export function directLoader(Fallback: LoaderCtor, o: DirectOptions): LoaderCtor {
  return class DirectLoader implements Loader<LoaderContext> {
    context: LoaderContext | null = null;
    stats: LoaderStats;
    private readonly config: unknown;
    private fallback: Loader<LoaderContext>;
    private abortController: AbortController | null = null;
    private timer: ReturnType<typeof setTimeout> | undefined;
    private done = false;
    private headers: Headers | null = null;
    private callbacks: LoaderCallbacks<LoaderContext> | null = null;
    private aborting = false;
    /** The bytes come through the bridge's loader (not the WebView's own fetch). */
    private bridged = false;

    constructor(config: unknown) {
      this.config = config;
      // hls.js takes the loader's stats object before it calls load(): the bridge's own loader is made now and its stats
      // are the ones everybody shares, whichever way the bytes come.
      this.fallback = new Fallback(config);
      this.stats = this.fallback.stats;
    }

    private bridge(context: LoaderContext, config: LoaderConfiguration, callbacks: LoaderCallbacks<LoaderContext>): void {
      this.bridged = true;
      const f = this.fallback;
      const fixed: LoaderCallbacks<LoaderContext> = {
        ...callbacks,
        onSuccess: (response, stats, ctx, details) => {
          const d = details as unknown as { responseURL?: string } | null;
          let shown = details;
          if (d && typeof d.responseURL === "string" && d.responseURL !== realUrl(d.responseURL)) {
            // an XHR's responseURL is read-only: a stand-in that answers the same questions
            const x = details as unknown as Record<string, unknown>;
            shown = new Proxy(x, { get: (t, k) => (k === "responseURL" ? realUrl(d.responseURL as string) : typeof t[k as string] === "function" ? (t[k as string] as (...a: unknown[]) => unknown).bind(t) : t[k as string]) }) as never;
          }
          callbacks.onSuccess({ ...response, url: realUrl(response.url) }, stats, ctx, shown);
        },
      };
      f.load(context, config, fixed);
    }

    load(context: LoaderContext, config: LoaderConfiguration, callbacks: LoaderCallbacks<LoaderContext>): void {
      this.context = context;
      this.callbacks = callbacks;
      const direct = o.fetch !== null && !o.headers && !o.hosts.has(context.url) && !context.headers;
      if (!direct) { this.bridge(context, config, callbacks); return; }
      const stats = this.stats;
      stats.loading.start = now();
      const ac = typeof AbortController === "function" ? new AbortController() : null;
      this.abortController = ac;
      const init: RequestInit = { method: "GET", cache: "no-store", ...(ac ? { signal: ac.signal } : {}) };
      if (context.rangeStart !== undefined && context.rangeEnd !== undefined) init.headers = { Range: `bytes=${context.rangeStart}-${context.rangeEnd - 1}` };
      const limit = config.loadPolicy?.maxLoadTimeMs ?? config.timeout ?? 0;
      if (limit > 0) {
        this.timer = setTimeout(() => {
          if (this.done) return;
          this.done = true;
          stats.aborted = true;
          ac?.abort();
          callbacks.onTimeout(stats, context, null);
        }, limit);
      }
      void (async () => {
        let res: Response;
        try {
          res = await (o.fetch as typeof fetch)(context.url, init);
        } catch {
          if (this.done) return; // aborted or timed out: already reported
          // Not an answer at all (CORS, certificate, no route): this host is for the bridge from now on.
          this.finish();
          o.hosts.add(context.url);
          this.done = false;
          stats.loading.start = 0; // the bridge's loader refuses a stats object that has been used
          this.bridge(context, config, callbacks);
          return;
        }
        if (this.done) return;
        stats.loading.first = Math.max(now(), stats.loading.start);
        this.headers = res.headers;
        const details = { responseURL: res.url || context.url, status: res.status, getResponseHeader: (n: string) => res.headers.get(n) } as unknown as Response;
        if (!res.ok && res.status !== 206) {
          this.finish();
          callbacks.onError({ code: res.status, text: res.statusText }, context, details, stats);
          return;
        }
        try {
          const data: string | ArrayBuffer = context.responseType === "arraybuffer" ? await res.arrayBuffer() : await res.text();
          if (this.done) return;
          this.finish();
          stats.loading.end = Math.max(now(), stats.loading.first);
          const size = typeof data === "string" ? data.length : data.byteLength;
          stats.loaded = stats.total = size;
          stats.chunkCount = 1;
          callbacks.onSuccess({ url: res.url || context.url, data, code: res.status }, stats, context, details);
        } catch {
          if (this.done) return;
          this.finish();
          callbacks.onError({ code: 0, text: "read failed" }, context, details, stats);
        }
      })();
    }

    /** Ends this load: the timer is gone and no later callback is reported. */
    private finish(): void {
      this.done = true;
      if (this.timer !== undefined) clearTimeout(this.timer);
      this.timer = undefined;
    }

    abort(): void {
      // hls.js answers an abort by destroying the loader, which aborts it again: once is enough.
      if (this.aborting) return;
      this.aborting = true;
      try {
        // Through the bridge the bridge's own loader does all of it (it knows a finished load from a running one).
        if (this.bridged) { this.fallback.abort(); return; }
        if (this.done) return;
        this.stats.aborted = true;
        this.finish();
        this.abortController?.abort();
        this.callbacks?.onAbort?.(this.stats, this.context as LoaderContext, null);
      } finally {
        this.aborting = false;
      }
    }

    /**
     * Like hls.js' own loaders: it ends the load and drops the callbacks, and reports nothing. (hls.js destroys a loader from
     * inside its own onSuccess: an "abort" reported from here would turn a finished load into a failed one.)
     */
    destroy(): void {
      this.callbacks = null;
      this.finish();
      this.abortController?.abort();
      this.abortController = null;
      this.fallback.destroy();
      // context stays, as in hls.js' own loaders: it is read after a load has ended
    }

    getCacheAge(): number | null {
      const age = this.headers?.get("age");
      return age ? parseFloat(age) : (this.fallback.getCacheAge?.() ?? null);
    }

    getResponseHeader(name: string): string | null {
      return this.headers ? this.headers.get(name) : (this.fallback.getResponseHeader?.(name) ?? null);
    }
  };
}
