import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { guardedOpener, guideOpener, playlistOpener, resolveEnd } from "./guideTransport";
import { installFetch } from "../platform/fetchXhr";

const ok = (u: string) => ({ ok: true, url: u, status: 200, json: async () => ({ url: "http://cdn.example/guide.xml.gz" }) }) as unknown as Response;

beforeEach(() => vi.stubEnv("DEV", false)); // a packaged TV app has no dev proxy
afterEach(() => { vi.unstubAllGlobals(); vi.unstubAllEnvs(); });

describe("a guide address that is only a signpost", () => {
  it("is asked where it ends after the browser refuses it, and read there", async () => {
    const asked: string[] = [];
    vi.stubGlobal("fetch", vi.fn(async (u: string) => {
      asked.push(u);
      if (u === "https://sign.example/guide-a.xml.gz") throw new TypeError("Failed to fetch");
      if (u.endsWith("/tv/resolve")) return ok(u);
      return { ok: true, url: u, status: 200 } as unknown as Response;
    }));
    const res = await guideOpener("")("https://sign.example/guide-a.xml.gz");
    expect(res.url).toBe("http://cdn.example/guide.xml.gz");
    expect(asked).toEqual(["https://sign.example/guide-a.xml.gz", "https://nutrokstore.xyz/skmate/tv/resolve", "http://cdn.example/guide.xml.gz"]);
    asked.length = 0;
    await guideOpener("")("https://sign.example/guide-a.xml.gz"); // the end is remembered: no second question
    expect(asked).toEqual(["http://cdn.example/guide.xml.gz"]);
  });

  it("keeps the first failure when the server knows no other end", async () => {
    vi.stubGlobal("fetch", vi.fn(async (u: string) => {
      if (u.endsWith("/tv/resolve")) return { ok: false, status: 400 } as unknown as Response;
      throw new TypeError("Failed to fetch");
    }));
    await expect(guideOpener("")("https://sign.example/guide-b.xml.gz")).rejects.toThrow("Failed to fetch");
  });

  it("never sends an address with a login in it, nor a playlist address", async () => {
    const f = vi.fn(async () => { throw new TypeError("Failed to fetch"); });
    vi.stubGlobal("fetch", f);
    expect(await resolveEnd("http://user:pass@host.example/guide.xml.gz")).toBeNull();
    expect(await resolveEnd("https://host.example/guide.xml.gz?token=abc")).toBeNull();
    expect(await resolveEnd("https://host.example/guide.xml.gz?username=a&password=b")).toBeNull();
    await expect(playlistOpener()("https://sign.example/list.m3u?token=abc")).rejects.toThrow("Failed to fetch");
    expect(f.mock.calls.map((c) => (c as unknown[])[0])).toEqual(["https://sign.example/list.m3u?token=abc"]);
  });

  it("takes only a web address from the server's answer", async () => {
    vi.stubGlobal("fetch", vi.fn(async () => ({ ok: true, status: 200, json: async () => ({ url: "file:///etc/passwd" }) }) as unknown as Response));
    expect(await resolveEnd("https://sign.example/guide-d.xml.gz")).toBeNull();
  });

  it("does not ask after an abort", async () => {
    const f = vi.fn(async () => { throw new TypeError("aborted"); });
    vi.stubGlobal("fetch", f);
    const ctl = new AbortController();
    ctl.abort();
    await expect(guideOpener("")("https://sign.example/guide-c.xml.gz", { signal: ctl.signal })).rejects.toThrow();
    expect(f).toHaveBeenCalledTimes(1);
  });
});

describe("a guide on a TV whose fetch is made of XMLHttpRequest (Tizen 2.4, #4990)", () => {
  /** Headers at once, then a piece every 20 ms; [pieces] of them make the file. */
  const slow = (pieces: number, stopped: () => void) => class {
    status = 0; statusText = ""; readyState = 0; response: ArrayBuffer | null = null; responseURL = ""; responseType = "";
    onload: (() => void) | null = null; onerror: (() => void) | null = null; onprogress: (() => void) | null = null; onreadystatechange: (() => void) | null = null;
    private timer: ReturnType<typeof setInterval> | undefined;
    open() { /* no address needed */ }
    setRequestHeader() { /* none */ }
    getResponseHeader() { return null; }
    abort() { clearInterval(this.timer); stopped(); }
    send() {
      let n = 0;
      setTimeout(() => { this.status = 200; this.readyState = 2; this.onreadystatechange?.(); }, 5);
      this.timer = setInterval(() => { this.onprogress?.(); if (++n < pieces) return; clearInterval(this.timer); this.readyState = 4; this.response = new Uint8Array([1, 2, 3]).buffer; this.onload?.(); }, 20);
    }
  };
  const opener = (cancelled = () => false) => {
    const w = {} as Window & { fetch?: unknown };
    installFetch(w);
    vi.stubGlobal("AbortController", undefined);
    return guardedOpener(w.fetch as never, cancelled, 100, 5);
  };
  it("comes in whole though it takes longer than a server is given to answer", async () => {
    vi.stubGlobal("XMLHttpRequest", slow(15, () => undefined)); // 300 ms of download, 100 ms to answer
    const res = await opener()("http://epg.example/guide.xml.gz");
    expect(new Uint8Array(await res.arrayBuffer())).toEqual(new Uint8Array([1, 2, 3]));
  });
  it("is stopped when it is no longer wanted, not left to run beside the next one", async () => {
    let stops = 0, off = false;
    vi.stubGlobal("XMLHttpRequest", slow(1000, () => { stops++; }));
    const res = await opener(() => off)("http://epg.example/guide.xml.gz");
    const body = res.arrayBuffer();
    off = true;
    await expect(body).rejects.toThrow("cancelled");
    expect(stops).toBe(1);
  });
});

describe("an update by hand", () => {
  const SIGNED = "http://tv.example/list.m3u?e=1&sign=abc";
  const seen: Array<[string, string | undefined, string | undefined]> = [];
  const answers = (refuse: boolean) => vi.fn(async (u: string, init?: RequestInit) => {
    const said = (init?.headers as Record<string, string> | undefined)?.["Cache-Control"];
    seen.push([u, said, init?.cache]);
    if (refuse && said) throw new TypeError("Failed to fetch"); // a web page: the server does not let the header through
    return ok(u);
  });
  beforeEach(() => { seen.length = 0; });

  it("goes past the disk of an engine that passes over no-store, the address left as it is", async () => {
    vi.stubGlobal("Request", class {});
    vi.stubGlobal("fetch", answers(false));
    await playlistOpener(true)(SIGNED, { cache: "no-store" });
    await guideOpener("", true, true)("http://tv.example/g.xml");
    await playlistOpener()(SIGNED); // by itself: as before
    expect(seen).toEqual([[SIGNED, "no-cache", "no-store"], ["http://tv.example/g.xml", "no-cache", undefined], [SIGNED, undefined, undefined]]);
  });
  it("asks as before where the header is refused, nobody else is troubled", async () => {
    vi.stubGlobal("Request", class {});
    vi.stubGlobal("fetch", answers(true));
    expect((await guideOpener("", true, true)("http://tv.example/h.xml")).status).toBe(200);
    expect(seen.map((x) => [x[0], x[1]])).toEqual([["http://tv.example/h.xml", "no-cache"], ["http://tv.example/h.xml", undefined]]);
  });
  it("adds nothing on an engine that heeds no-store", async () => {
    vi.stubGlobal("fetch", answers(false));
    await playlistOpener(true)(SIGNED, { cache: "no-store" });
    expect(seen).toEqual([[SIGNED, undefined, "no-store"]]);
  });
});
