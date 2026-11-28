import { describe, expect, it, vi } from "vitest";
import { BridgeHosts, directLoader, realUrl, webViewFetch } from "./engines/directLoader";

/** Stands for hls.js' own loader (the bridge): it answers every load with "bridge". */
class FakeBridge {
  context = null; stats = { aborted: false, loaded: 0, retry: 0, total: 0, chunkCount: 0, bwEstimate: 0, loading: { start: 0, first: 0, end: 0 }, parsing: { start: 0, end: 0 }, buffering: { start: 0, first: 0, end: 0 } };
  static loads: string[] = [];
  load(ctx: { url: string }, _c: unknown, cb: { onSuccess: (r: unknown, s: unknown, c: unknown, n: unknown) => void }) {
    FakeBridge.loads.push(ctx.url);
    cb.onSuccess({ url: ctx.url, data: "bridge" }, this.stats, ctx, null);
  }
  abort() { /* nothing */ } destroy() { /* nothing */ }
}

const config = { loadPolicy: { maxLoadTimeMs: 0 }, timeout: 0 } as never;
const run = (Loader: ReturnType<typeof directLoader>, url: string, responseType = "arraybuffer") =>
  new Promise<{ kind: string; arg?: unknown }>((resolve) => {
    const l = new Loader({});
    l.load({ url, responseType, type: "level" } as never, config, {
      onSuccess: (r: unknown) => resolve({ kind: "ok", arg: r }),
      onError: (e: unknown) => resolve({ kind: "error", arg: e }),
      onTimeout: () => resolve({ kind: "timeout" }),
    } as never);
  });

const reply = (body: string | ArrayBuffer, init: { status?: number } = {}) =>
  ({ ok: (init.status ?? 200) < 400, status: init.status ?? 200, statusText: "", url: "", headers: new Headers(), arrayBuffer: async () => body, text: async () => String(body) }) as unknown as Response;

describe("directLoader", () => {
  it("loads by the WebView's own fetch and never touches the bridge when that works", async () => {
    FakeBridge.loads = [];
    const fetchFn = vi.fn(async () => reply(new ArrayBuffer(8)));
    const L = directLoader(FakeBridge as never, { fetch: fetchFn as never, headers: undefined, hosts: new BridgeHosts() });
    const r = await run(L, "http://a.example/seg1.ts");
    expect(r.kind).toBe("ok");
    expect((r.arg as { data: ArrayBuffer }).data.byteLength).toBe(8);
    expect(FakeBridge.loads).toEqual([]);
  });

  it("returns text for a manifest", async () => {
    const L = directLoader(FakeBridge as never, { fetch: (async () => reply("#EXTM3U")) as never, headers: undefined, hosts: new BridgeHosts() });
    const r = await run(L, "http://a.example/index.m3u8", "text");
    expect((r.arg as { data: string }).data).toBe("#EXTM3U");
  });

  it("falls back to the bridge when the fetch fails, and remembers the host", async () => {
    FakeBridge.loads = [];
    const fetchFn = vi.fn(async () => { throw new TypeError("Failed to fetch"); });
    const hosts = new BridgeHosts();
    const L = directLoader(FakeBridge as never, { fetch: fetchFn as never, headers: undefined, hosts });
    const first = await run(L, "https://le.example/a.ts");
    expect((first.arg as { data: string }).data).toBe("bridge");
    expect(fetchFn).toHaveBeenCalledTimes(1);
    expect(hosts.has("https://le.example/other.ts")).toBe(true);
    await run(L, "https://le.example/b.ts"); // same host: straight to the bridge
    expect(fetchFn).toHaveBeenCalledTimes(1);
    expect(FakeBridge.loads).toEqual(["https://le.example/a.ts", "https://le.example/b.ts"]);
    await run(L, "http://fine.example/c.ts"); // another host still tries the direct way
    expect(fetchFn).toHaveBeenCalledTimes(2);
  });

  it("an HTTP error is an answer: reported as it is, no bridge", async () => {
    FakeBridge.loads = [];
    const L = directLoader(FakeBridge as never, { fetch: (async () => reply("", { status: 404 })) as never, headers: undefined, hosts: new BridgeHosts() });
    const r = await run(L, "http://a.example/gone.ts");
    expect(r).toEqual({ kind: "error", arg: { code: 404, text: "" } });
    expect(FakeBridge.loads).toEqual([]);
  });

  it("a source with request headers, or no WebView fetch, always uses the bridge", async () => {
    FakeBridge.loads = [];
    const fetchFn = vi.fn(async () => reply(new ArrayBuffer(1)));
    await run(directLoader(FakeBridge as never, { fetch: fetchFn as never, headers: { Referer: "x" }, hosts: new BridgeHosts() }), "http://a.example/1.ts");
    await run(directLoader(FakeBridge as never, { fetch: null, headers: undefined, hosts: new BridgeHosts() }), "http://a.example/2.ts");
    expect(fetchFn).not.toHaveBeenCalled();
    expect(FakeBridge.loads.length).toBe(2);
  });

  it("reports a timeout once", async () => {
    vi.useFakeTimers();
    const L = directLoader(FakeBridge as never, { fetch: (() => new Promise(() => undefined)) as never, headers: undefined, hosts: new BridgeHosts() });
    const out = new Promise<string>((resolve) => {
      new L({}).load({ url: "http://a.example/slow.ts", responseType: "arraybuffer", type: "media-fragment" } as never, { loadPolicy: { maxLoadTimeMs: 1000 } } as never,
        { onSuccess: () => resolve("ok"), onError: () => resolve("error"), onTimeout: () => resolve("timeout") } as never);
    });
    vi.advanceTimersByTime(1500);
    expect(await out).toBe("timeout");
    vi.useRealTimers();
  });
});

describe("BridgeHosts / webViewFetch", () => {
  it("compares hosts with their port, case-insensitively", () => {
    const h = new BridgeHosts();
    h.add("http://Cdn.Example:8080/x/y.ts?a=b");
    expect(h.has("http://cdn.example:8080/z.m3u8")).toBe(true);
    expect(h.has("http://cdn.example/z.m3u8")).toBe(false);
  });
  it("is the page's own fetch only where Capacitor kept one", () => {
    expect(webViewFetch({})).toBeNull();
    expect(typeof webViewFetch({ CapacitorWebFetch: () => undefined })).toBe("function");
  });
});

describe("directLoader abort", () => {
  it("a load the bridge finished is not marked aborted when hls.js destroys the loader afterwards", async () => {
    const L = directLoader(FakeBridge as never, { fetch: null, headers: undefined, hosts: new BridgeHosts() });
    const loader = new L({});
    await new Promise<void>((resolve) => {
      loader.load({ url: "http://a.example/x.ts", responseType: "arraybuffer", type: "media-fragment" } as never, config, { onSuccess: () => resolve(), onError: () => undefined, onTimeout: () => undefined } as never);
    });
    loader.destroy();
    expect(loader.stats.aborted).toBe(false);
  });

  it("destroying the loader from inside onSuccess reports no abort (hls.js does exactly that)", async () => {
    class Reporting extends FakeBridge {
      aborted = 0;
      override abort() { this.aborted++; }
    }
    const L = directLoader(Reporting as never, { fetch: null, headers: undefined, hosts: new BridgeHosts() });
    const loader = new L({});
    let aborts = 0;
    await new Promise<void>((resolve) => {
      loader.load({ url: "http://a.example/x.ts", responseType: "arraybuffer", type: "media-fragment" } as never, config, {
        onSuccess: () => { loader.destroy(); resolve(); }, onError: () => undefined, onTimeout: () => undefined, onAbort: () => { aborts++; },
      } as never);
    });
    expect(aborts).toBe(0);
    expect((loader as unknown as { fallback: Reporting }).fallback.aborted).toBe(0); // destroyed, not aborted
  });

  it("a finished direct load is not marked aborted either", async () => {
    const L = directLoader(FakeBridge as never, { fetch: (async () => reply(new ArrayBuffer(4))) as never, headers: undefined, hosts: new BridgeHosts() });
    const loader = new L({});
    let aborts = 0;
    await new Promise<void>((resolve) => {
      loader.load({ url: "http://a.example/y.ts", responseType: "arraybuffer", type: "media-fragment" } as never, config, { onSuccess: () => resolve(), onError: () => undefined, onTimeout: () => undefined, onAbort: () => { aborts++; } } as never);
    });
    loader.destroy();
    expect(loader.stats.aborted).toBe(false);
    expect(aborts).toBe(0);
  });

  it("survives hls.js destroying the loader from inside onAbort, and reports the abort once", () => {
    const L = directLoader(FakeBridge as never, { fetch: (() => new Promise(() => undefined)) as never, headers: undefined, hosts: new BridgeHosts() });
    const loader = new L({});
    let aborts = 0;
    loader.load({ url: "http://a.example/x.ts", responseType: "arraybuffer", type: "media-fragment" } as never, { loadPolicy: { maxLoadTimeMs: 0 } } as never, {
      onSuccess: () => undefined, onError: () => undefined, onTimeout: () => undefined,
      onAbort: () => { aborts++; loader.destroy(); },
    } as never);
    expect(() => loader.abort()).not.toThrow();
    expect(aborts).toBe(1);
    expect(() => loader.destroy()).not.toThrow();
  });
});

describe("realUrl", () => {
  it("takes the real address out of Capacitor's proxy address, and leaves any other alone", () => {
    expect(realUrl("http://localhost/_capacitor_http_interceptor_?u=https%3A%2F%2Ftv.example.ru%2Fnew%2Fstream.m3u8%3Fa%3D1")).toBe("https://tv.example.ru/new/stream.m3u8?a=1");
    expect(realUrl("http://50.7.1.2/iptv/a.ts")).toBe("http://50.7.1.2/iptv/a.ts");
    expect(realUrl("")).toBe("");
  });
  it("a manifest the bridge answers names the real address, so relative segments resolve against it", async () => {
    class ProxyBridge extends FakeBridge {
      override load(ctx: { url: string }, _c: unknown, cb: { onSuccess: (r: unknown, s: unknown, c: unknown, n: unknown) => void }) {
        cb.onSuccess({ url: "http://localhost/_capacitor_http_interceptor_?u=" + encodeURIComponent(ctx.url), data: "x" }, this.stats, ctx, { responseURL: "http://localhost/_capacitor_http_interceptor_?u=" + encodeURIComponent(ctx.url) });
      }
    }
    const L = directLoader(ProxyBridge as never, { fetch: null, headers: undefined, hosts: new BridgeHosts() });
    const r = await new Promise<{ url: string }>((resolve) => {
      new L({}).load({ url: "https://tv.example.ru/a/index.m3u8", responseType: "text", type: "level" } as never, config, { onSuccess: (x: { url: string }) => resolve(x), onError: () => undefined, onTimeout: () => undefined } as never);
    });
    expect(r.url).toBe("https://tv.example.ru/a/index.m3u8");
  });
});
